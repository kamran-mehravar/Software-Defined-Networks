package net.floodlightcontroller.networkbalance;

import net.floodlightcontroller.core.module.IFloodlightService;
import java.util.Map;

public interface INetworkBalanceService extends IFloodlightService {
    // Virtual endpoint management
    boolean addVirtualEndpoint(String name, String address, String mac);
    boolean removeVirtualEndpoint(String name);
    Map<String, Object> getEndpoints();
    
    // Backend node management
    boolean addBackendNode(String address, String mac, int port);
    boolean removeBackendNode(String address);

    Map<String, Object> getBackendNodes();
    
    // Statistics
    Map<String, Object> getStatistics();
    
    // Configuration
    boolean setStrategy(String strategy);
    boolean setRequestThreshold(int threshold); // Sets the consecutive N value
    boolean setConsecutiveN(String endpointName, int n); // Per-endpoint N value
    int getConsecutiveN(); // Get global N value
    
    // Static mapping management
    boolean setStaticMapping(String endpointName, String backendAddress);
    boolean removeStaticMapping(String endpointName);
    Map<String, String> getStaticMappings();
}