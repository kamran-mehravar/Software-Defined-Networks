package net.floodlightcontroller.networkbalance;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.projectfloodlight.openflow.protocol.*;
import org.projectfloodlight.openflow.protocol.action.*;
import org.projectfloodlight.openflow.protocol.match.Match;
import org.projectfloodlight.openflow.protocol.match.MatchField;
import org.projectfloodlight.openflow.types.*;
import org.restlet.Context;
import org.restlet.Restlet;
import org.restlet.routing.Router;

import net.floodlightcontroller.core.*;
import net.floodlightcontroller.core.module.FloodlightModuleContext;
import net.floodlightcontroller.core.module.FloodlightModuleException;
import net.floodlightcontroller.core.module.IFloodlightModule;
import net.floodlightcontroller.core.module.IFloodlightService;
import net.floodlightcontroller.packet.*;
import net.floodlightcontroller.restserver.IRestApiService;
import net.floodlightcontroller.restserver.RestletRoutable;
import net.floodlightcontroller.util.FlowModUtils;
/**
 * ==================================================
 *  Network Load Balancer Module (SDN / Floodlight)
 *
 *  Author      : Kamran Mehravar
 *  University  : University of Pisa
 *  Project     : Academic / Research Purposes Only
 *
 *  Security Notice:
 *  This project has been developed exclusively for
 *  educational and research use. Unauthorized 
 *  commercial or malicious usage is strictly prohibited.
 * ==================================================
 */
public class NetworkLoadBalancer implements IOFMessageListener, IFloodlightModule, INetworkBalanceService {
    
    protected IFloodlightProviderService floodlightProvider;
    protected IRestApiService restApiService;
    
    protected ArrayList<BackendNode> nodePool;
    protected ArrayList<VirtualEndpoint> endpoints;
    
    //Renamed from requestThreshold to consecutiveN for clarity
    private AtomicInteger consecutiveN = new AtomicInteger(3); // The N value for rotation
    private AtomicInteger flowIdleTimeout = new AtomicInteger(1); // Separate timeout for flows
    private BalanceStrategy strategy = BalanceStrategy.CYCLIC;
    
    // Tracking data - using ConcurrentHashMap for thread safety
    private Map<String, AtomicInteger> endpointStats = new ConcurrentHashMap<>();
    private AtomicInteger globalRequestCounter = new AtomicInteger(0);
    private Map<String, String> staticMappings = new ConcurrentHashMap<>();
    
    // Track request counts per endpoint for N-based rotation
    private Map<String, AtomicInteger> endpointRequestCounts = new ConcurrentHashMap<>();
    private Map<String, Integer> endpointCurrentBackendIndex = new ConcurrentHashMap<>();
    
    public enum BalanceStrategy {
        CYCLIC,
        MINIMAL_LOAD,
        CAPACITY_BASED
    }

    @Override
    public String getName() {
        return "NetworkLoadBalancer";
    }

    @Override
    public boolean isCallbackOrderingPrereq(OFType type, String name) {
        return false;
    }

    @Override
    public boolean isCallbackOrderingPostreq(OFType type, String name) {
        return false;
    }

    @Override
    public Collection<Class<? extends IFloodlightService>> getModuleServices() {
        Collection<Class<? extends IFloodlightService>> services = 
            new ArrayList<Class<? extends IFloodlightService>>();
        services.add(INetworkBalanceService.class);
        return services;
    }

    @Override
    public Map<Class<? extends IFloodlightService>, IFloodlightService> getServiceImpls() {
        Map<Class<? extends IFloodlightService>, IFloodlightService> services = 
            new HashMap<Class<? extends IFloodlightService>, IFloodlightService>();
        services.put(INetworkBalanceService.class, this);
        return services;
    }

    @Override
    public Collection<Class<? extends IFloodlightService>> getModuleDependencies() {
        Collection<Class<? extends IFloodlightService>> dependencies = 
            new ArrayList<Class<? extends IFloodlightService>>();
        dependencies.add(IFloodlightProviderService.class);
        dependencies.add(IRestApiService.class);
        return dependencies;
    }

    @Override
    public void init(FloodlightModuleContext context) throws FloodlightModuleException {
        System.out.println("\n==================================================");
        System.out.println("[NETWORK LOAD BALANCER INITIALIZATION]");
        System.out.println("--------------------------------------------------");
        System.out.println("    Developer     : Kamran Mehravar");
        System.out.println("    University    : University of Pisa");
        System.out.println("    Module        : NetworkLoadBalancer");
        System.out.println("    Status        : STARTING");
        System.out.println("    Description   : Activating SDN Load Balancer Module");
        System.out.println("==================================================\n");
        floodlightProvider = context.getServiceImpl(IFloodlightProviderService.class);
        restApiService = context.getServiceImpl(IRestApiService.class);
        
        nodePool = new ArrayList<BackendNode>();
        endpoints = new ArrayList<VirtualEndpoint>();
        staticMappings = new ConcurrentHashMap<>();
        endpointRequestCounts = new ConcurrentHashMap<>();
        endpointCurrentBackendIndex = new ConcurrentHashMap<>();
        
        System.out.println("Initializing default backend nodes...");
        this.addBackendNode("192.168.1.20", "00:00:00:00:02:14", 4);
        this.addBackendNode("192.168.1.21", "00:00:00:00:02:15", 5);
        this.addBackendNode("192.168.1.22", "00:00:00:00:02:16", 6);
        
        System.out.println("Default Consecutive N value: " + consecutiveN.get());
        System.out.println("Network Load Balancer initialized successfully");
    }

    @Override
    public void startUp(FloodlightModuleContext context) throws FloodlightModuleException {
        System.out.println("=== STARTING UP NETWORK LOAD BALANCER ===");
        
        floodlightProvider.addOFMessageListener(OFType.PACKET_IN, this);
        System.out.println("Registered as PACKET_IN message listener");
        
        restApiService.addRestletRoutable(new NetworkBalanceWebRoutable());
        System.out.println("REST API endpoints registered at base path: /nlb");
        
        System.out.println("Network Load Balancer startup complete");
    }

    @Override
    public Command receive(IOFSwitch sw, OFMessage msg, FloodlightContext cntx) {
        if (msg.getType() != OFType.PACKET_IN) {
            return Command.CONTINUE;
        }
        
        OFPacketIn pi = (OFPacketIn) msg;
        Ethernet eth = IFloodlightProviderService.bcStore.get(cntx,
                IFloodlightProviderService.CONTEXT_PI_PAYLOAD);
        
        if (eth == null) {
            return Command.CONTINUE;
        }
        
        // Handle ARP for virtual endpoints
        if (eth.isBroadcast() && eth.getPayload() instanceof ARP) {
            return processArpRequest(sw, pi, cntx, eth);
        }
        
        // Handle IP traffic to virtual endpoints
        if (eth.getPayload() instanceof IPv4) {
            IPv4 ipPacket = (IPv4) eth.getPayload();
            return processIpTraffic(sw, pi, cntx, eth, ipPacket);
        }
        
        return Command.CONTINUE;
    }
    
    private Command processArpRequest(IOFSwitch sw, OFPacketIn pi, 
            FloodlightContext cntx, Ethernet eth) {
        ARP arp = (ARP) eth.getPayload();
        
        if (arp.getOpCode() != ARP.OP_REQUEST) {
            return Command.CONTINUE;
        }
        
        IPv4Address queryIp = arp.getTargetProtocolAddress();
        
        // Check against virtual endpoints
        for (VirtualEndpoint endpoint : endpoints) {
     if (IPv4Address.of(endpoint.getAddress()).equals(queryIp)) {
        System.out.println("\n==================================================");
        System.out.println("[ARP REQUEST HANDLING]");
        System.out.println("--------------------------------------------------");
        System.out.println("  Source IP         : " + arp.getSenderProtocolAddress());
        System.out.println("  Target Virtual IP : " + endpoint.getAddress());
        System.out.println("  Virtual Endpoint  : " + endpoint.getName());
        System.out.println("  Action            : Sending ARP Reply");
        System.out.println("  Reply MAC         : " + endpoint.getMacAddress());
        System.out.println("==================================================");

        sendArpResponse(sw, pi, cntx, eth, arp, endpoint);

        System.out.println("\n==================================================");
        System.out.println("[ARP REPLY SENT]");
        System.out.println("--------------------------------------------------");
        System.out.println("  Virtual IP  : " + endpoint.getAddress());
        System.out.println("  Virtual MAC : " + endpoint.getMacAddress());
        System.out.println("  Destination : " + arp.getSenderProtocolAddress());
        System.out.println("==================================================");

        return Command.STOP;
         }
        }

        return Command.CONTINUE;
    }
    
    private void sendArpResponse(IOFSwitch sw, OFPacketIn pi, FloodlightContext cntx, 
            Ethernet eth, ARP request, VirtualEndpoint endpoint) {
        
        ARP response = (ARP) new ARP()
            .setHardwareType(ARP.HW_TYPE_ETHERNET)
            .setProtocolType(ARP.PROTO_TYPE_IP)
            .setHardwareAddressLength((byte) 6)
            .setProtocolAddressLength((byte) 4)
            .setOpCode(ARP.OP_REPLY)
            .setSenderHardwareAddress(MacAddress.of(endpoint.getMacAddress()))
            .setSenderProtocolAddress(IPv4Address.of(endpoint.getAddress()))
            .setTargetHardwareAddress(request.getSenderHardwareAddress())
            .setTargetProtocolAddress(request.getSenderProtocolAddress());
        
        Ethernet responseFrame = (Ethernet) new Ethernet()
            .setSourceMACAddress(MacAddress.of(endpoint.getMacAddress()))
            .setDestinationMACAddress(eth.getSourceMACAddress())
            .setEtherType(EthType.ARP)
            .setPayload(response);
        
        OFPacketOut.Builder builder = sw.getOFFactory().buildPacketOut();
        OFPort inputPort = pi.getMatch().get(MatchField.IN_PORT);
        
        builder.setActions(Collections.singletonList(
            sw.getOFFactory().actions().buildOutput()
                .setPort(inputPort)
                .build()));
        builder.setData(responseFrame.serialize());
        builder.setInPort(OFPort.CONTROLLER);
        builder.setBufferId(OFBufferId.NO_BUFFER);
        
        sw.write(builder.build());
    }
    
    private Command processIpTraffic(IOFSwitch sw, OFPacketIn pi, 
            FloodlightContext cntx, Ethernet eth, IPv4 packet) {
        
        IPv4Address targetIp = packet.getDestinationAddress();
        
        // Check for ICMP to log it specifically
        if (packet.getPayload() instanceof ICMP) {
            ICMP icmp = (ICMP) packet.getPayload();
            System.out.println("\n[ICMP PING DETECTED]");
            System.out.println("  Type: " + (icmp.getIcmpType() == ICMP.ECHO_REQUEST ? "ECHO REQUEST (Ping)" : "ECHO REPLY"));
            System.out.println("  Source: " + packet.getSourceAddress());
            System.out.println("  Target Virtual IP: " + targetIp);
            System.out.println("  ICMP Code: " + icmp.getIcmpCode());
            System.out.println("  Processing through load balancer...");
        }
        
        // Check if targeting virtual endpoint
        for (VirtualEndpoint endpoint : endpoints) {
            if (IPv4Address.of(endpoint.getAddress()).equals(targetIp)) {
                handleLoadBalancing(sw, pi, cntx, eth, packet, endpoint);
                return Command.STOP;
            }
        }
        
        return Command.CONTINUE;
    }
    
    private void handleLoadBalancing(IOFSwitch sw, OFPacketIn pi, 
            FloodlightContext cntx, Ethernet eth, IPv4 packet, VirtualEndpoint endpoint) {
        
        System.out.println("\n==================================================");
        System.out.println("[LOAD BALANCING REQUEST]");
        System.out.println("  Source IP: " + packet.getSourceAddress());
        System.out.println("  Target Virtual IP: " + endpoint.getAddress());
        System.out.println("  Virtual Endpoint: " + endpoint.getName());
        
        String protocol = "Unknown";
        if (packet.getPayload() instanceof TCP) protocol = "TCP";
        else if (packet.getPayload() instanceof UDP) protocol = "UDP";
        else if (packet.getPayload() instanceof ICMP) protocol = "ICMP (ping/traceroute)";
        System.out.println("  Protocol: " + protocol);
        
        BackendNode selectedNode = null;
        
        if (endpoint.hasStaticMapping()) {
            // Static mapping mode
            System.out.println("\n >>>>>>[STATIC MAPPING ACTIVE]");
            String staticBackendAddress = endpoint.getStaticBackendAddress();
            selectedNode = findBackendNodeByAddress(staticBackendAddress);
            
            if (selectedNode != null) {
                System.out.println("  Endpoint: " + endpoint.getName());
                System.out.println("  Statically mapped to: " + selectedNode.getAddress());
                System.out.println("  Node MAC: " + selectedNode.getMacAddress());
            } else {
                System.out.println("  WARN: Static mapping failed, backend not found: " + staticBackendAddress);
                System.out.println("  Falling back to dynamic mapping...");
                selectedNode = selectBackendWithRotation(endpoint);
            }
        } else {
            // Dynamic mapping with N-based rotation
            System.out.println(" \n[DAYNAMIC MAPPING ACTIVE]");
            selectedNode = selectBackendWithRotation(endpoint);
        }
        
        if (selectedNode == null) {
            System.out.println("  ERROR: No backend nodes available!");
            return;
        }

        System.out.println("\n==================================================");
        System.out.println("[BACKEND SELECTION]");
        System.out.println("--------------------------------------------------");
        System.out.println("  Address            : " + selectedNode.getAddress());
        System.out.println("  MAC                : " + selectedNode.getMacAddress());
        System.out.println("  Port               : " + selectedNode.getPortNumber());
        System.out.println("  Active Connections : " + selectedNode.getActiveConnections());
        System.out.println("==================================================");
        
        // Update global statistics
        globalRequestCounter.incrementAndGet();
        String statsKey = endpoint.getName() + "->" + selectedNode.getAddress();
        endpointStats.putIfAbsent(statsKey, new AtomicInteger(0));
        endpointStats.get(statsKey).incrementAndGet();
        
        // Install traffic rules
        createForwardRule(sw, pi, packet, endpoint, selectedNode);
        createReverseRule(sw, pi, packet, endpoint, selectedNode);
        
        // Handle current packet
        forwardCurrentPacket(sw, pi, eth, packet, selectedNode);
        
        System.out.println("==================================================\n");
    }
    
    private BackendNode selectBackendWithRotation(VirtualEndpoint endpoint) {
        if (nodePool.isEmpty()) {
            return null;
        }
        
        String endpointName = endpoint.getName();
        int nValue = consecutiveN.get();
        
        System.out.println("\n >>>>>[DYNAMIC MAPPING ACTIVE]");
        System.out.println("  Mode: DYNAMIC");
        System.out.println("  Consecutive N value: " + nValue);
        
        // Get or initialize request count for this endpoint
        endpointRequestCounts.putIfAbsent(endpointName, new AtomicInteger(0));
        AtomicInteger requestCount = endpointRequestCounts.get(endpointName);
        
        // Get or initialize backend index for this endpoint
        endpointCurrentBackendIndex.putIfAbsent(endpointName, 0);
        int currentBackendIndex = endpointCurrentBackendIndex.get(endpointName);
        
        // Get current request count for the current backend
        int currentCount = requestCount.get();
        System.out.println("\n==================================================");
        System.out.println("[REQUEST COUNTING]");
        System.out.println("--------------------------------------------------");
        System.out.println(" Current Request Count : " + currentCount);
        System.out.println(" Current Backend Index : " + currentBackendIndex);
        System.out.println("==================================================");
        
        // Check if we need to rotate to the next backend
        if (currentCount >= nValue) {
            // Time to rotate to next backend
            currentBackendIndex = (currentBackendIndex + 1) % nodePool.size();
            endpointCurrentBackendIndex.put(endpointName, currentBackendIndex);
            requestCount.set(1); // Reset to 1 for the new backend
            System.out.println("\n ===============================================");
            System.out.println(" >>>>>>>>> ROTATING TO NEXT BACKEND <<<<<<<<<<<<<<");
            System.out.println("--------------------------------------------------");
            System.out.println("  Endpoint: " + endpointName);
            System.out.println("  New backend index: " + currentBackendIndex);
            System.out.println("  Request 1 of " + nValue + " for new backend");
            System.out.println(" ===============================================");
        } else {
            // Increment request count for current backend
            requestCount.incrementAndGet();
            System.out.println("  Request " + (currentCount + 1) + " of " + nValue + " for current backend");
        }
        
        BackendNode selectedNode = nodePool.get(currentBackendIndex);
        selectedNode.incrementConnections();
        
        return selectedNode;
    }
    
    private BackendNode findBackendNodeByAddress(String address) {
        for (BackendNode node : nodePool) {
            if (node.getAddress().equals(address)) {
                return node;
            }
        }
        return null;
    }
    
    private void createForwardRule(IOFSwitch sw, OFPacketIn pi, IPv4 packet, 
            VirtualEndpoint endpoint, BackendNode node) {
        System.out.println(" \n===============================================");        
        System.out.println(" [INSTALLING FORWARD FLOW RULE]");
        System.out.println(" -------------------------------------------------");   
        System.out.println("  Match:");
        System.out.println("    - Eth Type: IPv4");
        System.out.println("    - Source IP: " + packet.getSourceAddress());
        System.out.println("    - Dest IP: " + endpoint.getAddress() + " (Virtual)");
        System.out.println("  Actions:");
        System.out.println("    - Rewrite Dest MAC: " + endpoint.getMacAddress() + " -> " + node.getMacAddress());
        System.out.println("    - Rewrite Dest IP: " + endpoint.getAddress() + " -> " + node.getAddress());
        System.out.println("  Timeout: " + flowIdleTimeout.get() + " seconds");
        System.out.println("==================================================");
        
        OFFlowAdd.Builder flowBuilder = sw.getOFFactory().buildFlowAdd();
        OFActions actions = sw.getOFFactory().actions();
        
        // Match criteria
        Match.Builder matchBuilder = sw.getOFFactory().buildMatch();
        matchBuilder.setExact(MatchField.ETH_TYPE, EthType.IPv4)
          .setExact(MatchField.IPV4_DST, IPv4Address.of(endpoint.getAddress()))
          .setExact(MatchField.IPV4_SRC, packet.getSourceAddress());
        
        // Actions for rewriting destination
        ArrayList<OFAction> actionList = new ArrayList<OFAction>();
        
        actionList.add(actions.buildSetField()
                .setField(
                    sw.getOFFactory().oxms().buildEthDst()
                    .setValue(MacAddress.of(node.getMacAddress()))
                    .build()
                )
                .build());
        
        actionList.add(actions.buildSetField()
                .setField(
                    sw.getOFFactory().oxms().buildIpv4Dst()
                    .setValue(IPv4Address.of(node.getAddress()))
                    .build()
                )
                .build());
        
        actionList.add(actions.buildOutput()
                .setPort(OFPort.TABLE)
                .build());
        
        flowBuilder.setMatch(matchBuilder.build())
           .setActions(actionList)
           .setIdleTimeout(flowIdleTimeout.get())
           .setHardTimeout(0)
           .setPriority(FlowModUtils.PRIORITY_HIGH)
           .setBufferId(OFBufferId.NO_BUFFER)
           .setOutPort(OFPort.ANY);
        
        sw.write(flowBuilder.build());
        System.out.println(" >>>> Forward rule installed successfully");
    }
    
    private void createReverseRule(IOFSwitch sw, OFPacketIn pi, IPv4 packet, 
            VirtualEndpoint endpoint, BackendNode node) {
        
        System.out.println(" \n ===============================================");   
        System.out.println(" [INSTALLING REVERSE FLOW RULE]");
        System.out.println("--------------------------------------------------");
        System.out.println("  Match:");
        System.out.println("    - Eth Type: IPv4");
        System.out.println("    - Source IP: " + node.getAddress() + " (Backend)");
        System.out.println("    - Dest IP: " + packet.getSourceAddress());
        System.out.println("  Actions:");
        System.out.println("    - Rewrite Source MAC: " + node.getMacAddress() + " -> " + endpoint.getMacAddress());
        System.out.println("    - Rewrite Source IP: " + node.getAddress() + " -> " + endpoint.getAddress());
        System.out.println("  Timeout: " + flowIdleTimeout.get() + " seconds");
        System.out.println("==================================================");
        
        OFFlowAdd.Builder flowBuilder = sw.getOFFactory().buildFlowAdd();
        OFActions actions = sw.getOFFactory().actions();
        
        // Match return traffic
        Match.Builder matchBuilder = sw.getOFFactory().buildMatch();
        matchBuilder.setExact(MatchField.ETH_TYPE, EthType.IPv4)
          .setExact(MatchField.IPV4_SRC, IPv4Address.of(node.getAddress()))
          .setExact(MatchField.IPV4_DST, packet.getSourceAddress());
        
        // Actions to restore virtual endpoint identity
        ArrayList<OFAction> actionList = new ArrayList<OFAction>();
        
        actionList.add(actions.buildSetField()
                .setField(
                    sw.getOFFactory().oxms().buildEthSrc()
                    .setValue(MacAddress.of(endpoint.getMacAddress()))
                    .build()
                )
                .build());
        
        actionList.add(actions.buildSetField()
                .setField(
                    sw.getOFFactory().oxms().buildIpv4Src()
                    .setValue(IPv4Address.of(endpoint.getAddress()))
                    .build()
                )
                .build());
        
        actionList.add(actions.buildOutput()
                .setPort(pi.getMatch().get(MatchField.IN_PORT))
                .build());
        
        flowBuilder.setMatch(matchBuilder.build())
           .setActions(actionList)
           .setIdleTimeout(flowIdleTimeout.get())
           .setHardTimeout(0)
           .setPriority(FlowModUtils.PRIORITY_HIGH)
           .setBufferId(OFBufferId.NO_BUFFER)
           .setOutPort(OFPort.ANY);
        
        sw.write(flowBuilder.build());
        System.out.println("  <<<<< Reverse rule installed successfully");
    }
    
    private void forwardCurrentPacket(IOFSwitch sw, OFPacketIn pi, Ethernet eth, 
            IPv4 packet, BackendNode node) {
        
        System.out.println("\n=====>>>[FORWARDING CURRENT PACKET]");
        System.out.println("  Modifying packet headers...");
        System.out.println("  New Dest MAC: " + node.getMacAddress());
        System.out.println("  New Dest IP: " + node.getAddress());
        
        
        // Modify packet for selected backend
        Ethernet modifiedFrame = transformPacket(eth, node);
        
        OFPacketOut.Builder builder = sw.getOFFactory().buildPacketOut();
        
        builder.setActions(Collections.singletonList(
            sw.getOFFactory().actions().buildOutput()
                .setPort(OFPort.TABLE)
                .build()));
        builder.setData(modifiedFrame.serialize());
        builder.setInPort(pi.getMatch().get(MatchField.IN_PORT));
        builder.setBufferId(OFBufferId.NO_BUFFER);
        
        sw.write(builder.build());
        System.out.println("  Packet forwarded successfully!");
    }
    
    private Ethernet transformPacket(Ethernet originalFrame, BackendNode node) {
        // Create a new Ethernet frame based on the original
        Ethernet transformedFrame = new Ethernet();
        transformedFrame.deserialize(originalFrame.serialize(), 0, originalFrame.serialize().length);
        
        IPv4 ipPacket = (IPv4) transformedFrame.getPayload();
        
        // Update addressing to backend node
        transformedFrame.setDestinationMACAddress(MacAddress.of(node.getMacAddress()));
        ipPacket.setDestinationAddress(IPv4Address.of(node.getAddress()));
        
        // Recalculate checksum
        ipPacket.resetChecksum();
        
        return transformedFrame;
    }
    
    // INetworkBalanceService implementation
    @Override
    public boolean addVirtualEndpoint(String name, String address, String mac) {
            System.out.println("\n==================================================");
            System.out.println("[API CALL: ADD VIRTUAL ENDPOINT]");
            System.out.println("--------------------------------------------------");
            System.out.println("  Name    : " + name);
            System.out.println("  Address : " + address);
            System.out.println("  MAC     : " + mac);
            System.out.println("==================================================");
        
        for (VirtualEndpoint endpoint : endpoints) {
            if (endpoint.getName().equals(name) || endpoint.getAddress().equals(address)) {
                System.out.println("WARN: Endpoint already exists: " + name + 
                                 " or address " + address + " already in use");
                return false;
            }
        }
        
        VirtualEndpoint newEndpoint = new VirtualEndpoint(name, address, mac);
        endpoints.add(newEndpoint);
        
        // Initialize tracking for this endpoint
        endpointRequestCounts.put(name, new AtomicInteger(0));
        endpointCurrentBackendIndex.put(name, 0);
        
        System.out.println("Virtual endpoint created successfully: " + name);
        System.out.println("Total endpoints: " + endpoints.size());
        return true;
    }
    
    @Override
    public boolean removeVirtualEndpoint(String name) {
        System.out.println("\n==================================================");
        System.out.println("[API CALL: REMOVE VIRTUAL ENDPOINT]");
        System.out.println("--------------------------------------------------");
        System.out.println("  Name : " + name);
        System.out.println("==================================================");
        
        boolean removed = endpoints.removeIf(endpoint -> endpoint.getName().equals(name));
        if (removed) {
            // Clean up tracking data
            endpointRequestCounts.remove(name);
            endpointCurrentBackendIndex.remove(name);
            staticMappings.remove(name);
            
            System.out.println("Virtual endpoint removed: " + name);
            System.out.println("Remaining endpoints: " + endpoints.size());
        } else {
            System.out.println("WARN: Virtual endpoint not found: " + name);
        }
        return removed;
    }
    
    @Override
    public boolean addBackendNode(String address, String mac, int port) {
        System.out.println("\n=================================================="); 
        System.out.println(" [API CALL: ADD BACKEND NODE]");
        System.out.println("--------------------------------------------------");  
        System.out.println("Address: " + address + ", MAC: " + mac + ", Port: " + port);
        
        for (BackendNode node : nodePool) {
            if (node.getAddress().equals(address) || node.getMacAddress().equals(mac)) {
                System.out.println("WARN: Backend node already exists: " + address + 
                                 " or MAC " + mac + " already in use");
                return false;
            }
        }
        
        BackendNode newNode = new BackendNode(address, mac, port);
        nodePool.add(newNode);
        System.out.println("Backend node added successfully: " + address);
        System.out.println("Total backend nodes: " + nodePool.size());
        return true;
    }
    @Override
     public boolean removeBackendNode(String address) {
        System.out.println("\n=================================================="); 
        System.out.println(" [API CALL: REMOVE BACKEND NODE ]");
        System.out.println("--------------------------------------------------");  
        System.out.println("Address: " + address);

        // پیدا کردن نود
        BackendNode toRemove = null;
        for (BackendNode n : nodePool) {
            if (n.getAddress().equals(address)) { // nodePool در این کلاس نگه‌داری می‌شود
                toRemove = n;
                break;
            }
        }
        if (toRemove == null) {
            System.out.println("WARN: Backend node not found: " + address);
            return false;
        }

        // حذف نود
        nodePool.remove(toRemove);
        System.out.println("Backend node removed: " + address);
        System.out.println("Remaining backend nodes: " + nodePool.size());

        // پاک‌سازی مپینگ‌های استاتیک وابسته به این نود
        for (VirtualEndpoint ep : endpoints) {
            if (address.equals(ep.getStaticBackendAddress())) {
                ep.setStaticBackendAddress(null);
                staticMappings.remove(ep.getName());
                // وقتی از استاتیک به داینامیک برمی‌گردیم، کانترها ریست شوند
                endpointRequestCounts.put(ep.getName(), new java.util.concurrent.atomic.AtomicInteger(0));
                endpointCurrentBackendIndex.put(ep.getName(), 0);
                System.out.println("Cleared static mapping for endpoint: " + ep.getName());
            }
        }

        // آپدیت اندیس‌های چرخش N-تایی برای همه اندپوینت‌ها
        for (String epName : endpointCurrentBackendIndex.keySet()) {
            int size = nodePool.size();
            if (size == 0) {
                endpointCurrentBackendIndex.put(epName, 0);
                endpointRequestCounts.getOrDefault(epName, new java.util.concurrent.atomic.AtomicInteger(0)).set(0);
            } else {
                int idx = endpointCurrentBackendIndex.getOrDefault(epName, 0);
                endpointCurrentBackendIndex.put(epName, idx % size);
            }
        }

        return true;
    }

    
    @Override
    public Map<String, Object> getEndpoints() {
          System.out.println("\n==================================================");  
          System.out.println("  [API CALL: GET ENDPOINTS]");
          System.out.println("--------------------------------------------------");  
        Map<String, Object> result = new HashMap<>();
        for (VirtualEndpoint endpoint : endpoints) {
            Map<String, Object> endpointInfo = new HashMap<>();
            endpointInfo.put("address", endpoint.getAddress());
            endpointInfo.put("mac", endpoint.getMacAddress());
            endpointInfo.put("staticMapping", endpoint.getStaticBackendAddress());
            
            // Add current rotation state
            String name = endpoint.getName();
            endpointInfo.put("currentRequestCount", endpointRequestCounts.getOrDefault(name, new AtomicInteger(0)).get());
            endpointInfo.put("currentBackendIndex", endpointCurrentBackendIndex.getOrDefault(name, 0));
            
            result.put(name, endpointInfo);
        }
        System.out.println("Returning " + result.size() + " endpoints");
        return result;
    }
    
    @Override
    public Map<String, Object> getBackendNodes() {
          System.out.println("\n==================================================");   
          System.out.println(" [API CALL: GET BACKEND NODES]");
          System.out.println("--------------------------------------------------");  
        Map<String, Object> result = new HashMap<>();
        for (BackendNode node : nodePool) {
            Map<String, Object> nodeInfo = new HashMap<>();
            nodeInfo.put("mac", node.getMacAddress());
            nodeInfo.put("port", node.getPortNumber());
            nodeInfo.put("connections", node.getActiveConnections());
            nodeInfo.put("active", node.isActive());
            result.put(node.getAddress(), nodeInfo);
        }
        System.out.println("Returning " + result.size() + " backend nodes");
        return result;
    }
    
    @Override
    public Map<String, Object> getStatistics() {
        System.out.println("\n==================================================");  
        System.out.println("  [API CALL: GET STATISTICS]");
        System.out.println("--------------------------------------------------");  

        Map<String, Object> stats = new HashMap<>();
        stats.put("totalRequests", globalRequestCounter.get());
        stats.put("consecutiveN", consecutiveN.get());
        stats.put("flowIdleTimeout", flowIdleTimeout.get());
        
        // Convert AtomicInteger to regular Integer for JSON serialization
        Map<String, Integer> endpointStatsSimple = new HashMap<>();
        for (Map.Entry<String, AtomicInteger> entry : endpointStats.entrySet()) {
            endpointStatsSimple.put(entry.getKey(), entry.getValue().get());
        }
        stats.put("endpointStats", endpointStatsSimple);
        
        // Add rotation state for each endpoint
        Map<String, Object> rotationState = new HashMap<>();
        for (VirtualEndpoint endpoint : endpoints) {
            Map<String, Object> state = new HashMap<>();
            String name = endpoint.getName();
            state.put("requestCount", endpointRequestCounts.getOrDefault(name, new AtomicInteger(0)).get());
            state.put("backendIndex", endpointCurrentBackendIndex.getOrDefault(name, 0));
            state.put("hasStaticMapping", endpoint.hasStaticMapping());
            rotationState.put(name, state);
        }
        stats.put("rotationState", rotationState);
        
        System.out.println("Returning statistics with " + globalRequestCounter.get() + " total requests");
        return stats;
    }
    
    @Override
    public boolean setStrategy(String strategyName) {
        System.out.println("\n=== API CALL: SET STRATEGY ===");
        System.out.println("Current strategy: " + strategy + 
                          ", New strategy: " + strategyName);
        
        try {
            BalanceStrategy newStrategy = BalanceStrategy.valueOf(strategyName.toUpperCase());
            strategy = newStrategy;
            System.out.println("Strategy changed successfully to: " + strategy);
            return true;
        } catch (IllegalArgumentException e) {
            System.out.println("ERROR: Invalid strategy name: " + strategyName);
            return false;
        }
    }
    
    @Override
    public boolean setRequestThreshold(int threshold) {
        System.out.println("\n==================================================");  
        System.out.println("  [API CALL: SET CONSECUTIVE N VALUE]");
        System.out.println("--------------------------------------------------");   
        System.out.println("Current Consecutive N: " + consecutiveN.get() + 
                          ", New Consecutive N: " + threshold);
        
        if (threshold > 0) {
            consecutiveN.set(threshold);
            
            // Reset all endpoint counters when N changes
            for (String endpointName : endpointRequestCounts.keySet()) {
                endpointRequestCounts.get(endpointName).set(0);
            }
            
            System.out.println("Consecutive N value changed successfully to: " + threshold);
            System.out.println("All endpoint request counters have been reset");
            return true;
        }
        System.out.println("ERROR: Invalid N value: " + threshold + " (must be > 0)");
        return false;
    }
    
    @Override
    public boolean setStaticMapping(String endpointName, String backendAddress) {
        System.out.println("\n==================================================");   
        System.out.println(" [API CALL: SET STATIC MAPPING ]");
        System.out.println("--------------------------------------------------");   
        System.out.println("Endpoint: " + endpointName + " -> Backend: " + backendAddress);
        
        // Verify backend exists
        BackendNode backendNode = findBackendNodeByAddress(backendAddress);
        if (backendNode == null) {
            System.out.println("ERROR: Backend node not found: " + backendAddress);
            return false;
        }
        
        // Find endpoint and set static mapping
        for (VirtualEndpoint endpoint : endpoints) {
            if (endpoint.getName().equals(endpointName)) {
                endpoint.setStaticBackendAddress(backendAddress);
                staticMappings.put(endpointName, backendAddress);
                
                // Reset counters when switching to static
                endpointRequestCounts.put(endpointName, new AtomicInteger(0));
                endpointCurrentBackendIndex.put(endpointName, 0);
                
                System.out.println("Static mapping set successfully");
                System.out.println("Endpoint " + endpointName + " is now statically mapped to " + backendAddress);
                return true;
            }
        }
        
        System.out.println("ERROR: Endpoint not found: " + endpointName);
        return false;
    }
    
    @Override
    public boolean removeStaticMapping(String endpointName) {
        System.out.println("\n==================================================");    
        System.out.println(" [API CALL: REMOVE STATIC MAPPING]");
        System.out.println("--------------------------------------------------");     
        System.out.println("Endpoint: " + endpointName);
        
        for (VirtualEndpoint endpoint : endpoints) {
            if (endpoint.getName().equals(endpointName)) {
                String previousMapping = endpoint.getStaticBackendAddress();
                endpoint.setStaticBackendAddress(null);
                staticMappings.remove(endpointName);
                
                // Reset counters when switching back to dynamic
                endpointRequestCounts.put(endpointName, new AtomicInteger(0));
                endpointCurrentBackendIndex.put(endpointName, 0);
                
                System.out.println("Static mapping removed successfully");
                System.out.println("Endpoint " + endpointName + " was mapped to " + previousMapping);
                System.out.println("Endpoint " + endpointName + " is now using DYNAMIC mapping");
                System.out.println("Rotation will start from backend index 0");
                return true;
            }
        }
        
        System.out.println("ERROR: Endpoint not found: " + endpointName);
        return false;
    }
    
    @Override
    public Map<String, String> getStaticMappings() {
        System.out.println("\n==================================================");     
        System.out.println("  [API CALL: GET STATIC MAPPINGS]");
        System.out.println("--------------------------------------------------");  
        System.out.println("Current static mappings: " + staticMappings.size());
        for (Map.Entry<String, String> entry : staticMappings.entrySet()) {
            System.out.println("  " + entry.getKey() + " -> " + entry.getValue());
        }
        return new HashMap<>(staticMappings);
    }
    
    @Override
    public boolean setConsecutiveN(String endpointName, int n) {
         System.out.println("\n==================================================");      
        System.out.println(" [API CALL: SET CONSECUTIVE N FOR ENDPOINT]");
        System.out.println("--------------------------------------------------");    
        System.out.println("Endpoint: " + endpointName + ", New N: " + n);
        
        if (n <= 0) {
            System.out.println("ERROR: Invalid N value: " + n + " (must be > 0)");
            return false;
        }
        
        // Find the endpoint
        for (VirtualEndpoint endpoint : endpoints) {
            if (endpoint.getName().equals(endpointName)) {
                // For per-endpoint N, we could store it in the endpoint
                // For now, we'll use the global N value
                consecutiveN.set(n);
                
                // Reset counter for this endpoint
                endpointRequestCounts.put(endpointName, new AtomicInteger(0));
                
                System.out.println("Consecutive N for endpoint " + endpointName + " set to: " + n);
                return true;
            }
        }
        
        System.out.println("ERROR: Endpoint not found: " + endpointName);
        return false;
    }
    
    @Override
    public int getConsecutiveN() {
        return consecutiveN.get();
    }
    
    public class NetworkBalanceWebRoutable implements RestletRoutable {
        @Override
        public Restlet getRestlet(Context context) {
            Router router = new Router(context);
            
            router.attach("/endpoints/json", EndpointResource.class);
            router.attach("/nodes/json", NodeResource.class);
            router.attach("/stats/json", StatsResource.class);
            router.attach("/config/strategy/json", StrategyConfigResource.class);
            router.attach("/config/n/json", ConsecutiveNConfigResource.class); // FIXED
            router.attach("/mapping/static/json", StaticMappingResource.class);
            
            return router;
        }

        @Override
        public String basePath() {
            return "/nlb";
        }
    }
}