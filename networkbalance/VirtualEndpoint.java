package net.floodlightcontroller.networkbalance;

import java.util.concurrent.atomic.AtomicInteger;

public class VirtualEndpoint {
    
    private String name;
    private String address;
    private String macAddress;
    private AtomicInteger currentNodeIndex;
    private AtomicInteger requestCount;
    private boolean isEnabled;
    private String staticBackendAddress;
    
    public VirtualEndpoint() {
        this.name = "";
        this.address = "";
        this.macAddress = "";
        this.currentNodeIndex = new AtomicInteger(0);
        this.requestCount = new AtomicInteger(0);
        this.isEnabled = true;
        this.staticBackendAddress = null;
    }
    
    public VirtualEndpoint(String name, String address, String macAddress) {
        this.name = name != null ? name : "";
        this.address = address != null ? address : "";
        this.macAddress = macAddress != null ? macAddress : "";
        this.currentNodeIndex = new AtomicInteger(0);
        this.requestCount = new AtomicInteger(0);
        this.isEnabled = true;
        this.staticBackendAddress = null;
    }
    
    // Getters
    public String getName() {
        return name;
    }
    
    public String getAddress() {
        return address;
    }
    
    public String getMacAddress() {
        return macAddress;
    }
    
    public int getCurrentNodeIndex() {
        return currentNodeIndex.get();
    }
    
    public int getRequestCount() {
        return requestCount.get();
    }
    
    public boolean isEnabled() {
        return isEnabled;
    }
    
    public String getStaticBackendAddress() {
        return staticBackendAddress;
    }
    
    // Setters
    public void setName(String name) {
        this.name = name != null ? name : "";
    }
    
    public void setAddress(String address) {
        this.address = address != null ? address : "";
    }
    
    public void setMacAddress(String macAddress) {
        this.macAddress = macAddress != null ? macAddress : "";
    }
    
    public void setEnabled(boolean enabled) {
        this.isEnabled = enabled;
    }
    
    public void setStaticBackendAddress(String backendAddress) {
        this.staticBackendAddress = backendAddress;
    }
    
    // Operations
    public void advanceNodeIndex() {
        currentNodeIndex.incrementAndGet();
    }
    
    public void resetNodeIndex() {
        currentNodeIndex.set(0);
    }
    
    public void incrementRequestCount() {
        requestCount.incrementAndGet();
    }
    
    public void resetRequestCount() {
        requestCount.set(0);
    }
    
    public boolean hasStaticMapping() {
        return staticBackendAddress != null && !staticBackendAddress.isEmpty();
    }
    
    @Override
    public String toString() {
        return "VirtualEndpoint{" +
               "name='" + name + '\'' +
               ", address='" + address + '\'' +
               ", macAddress='" + macAddress + '\'' +
               ", enabled=" + isEnabled +
               ", staticMapping=" + (hasStaticMapping() ? staticBackendAddress : "none") +
               ", requestCount=" + requestCount.get() +
               ", nodeIndex=" + currentNodeIndex.get() +
               '}';
    }
}