package net.floodlightcontroller.networkbalance;

import java.util.concurrent.atomic.AtomicInteger;

public class BackendNode {
    
    private String address;
    private String macAddress;
    private int portNumber;
    private AtomicInteger activeConnections;
    private boolean isActive;
    
    public BackendNode() {
        this.address = null;
        this.macAddress = null;
        this.portNumber = 0;
        this.activeConnections = new AtomicInteger(0);
        this.isActive = true;
    }
    
    public BackendNode(String address, String macAddress, int portNumber) {
        this.address = address;
        this.macAddress = macAddress;
        this.portNumber = portNumber;
        this.activeConnections = new AtomicInteger(0);
        this.isActive = true;
    }
    
    // Getters
    public String getAddress() {
        return address;
    }
    
    public String getMacAddress() {
        return macAddress;
    }
    
    public int getPortNumber() {
        return portNumber;
    }
    
    public int getActiveConnections() {
        return activeConnections.get();
    }
    
    public boolean isActive() {
        return isActive;
    }
    
    // Setters
    public void setAddress(String address) {
        this.address = address;
    }
    
    public void setMacAddress(String macAddress) {
        this.macAddress = macAddress;
    }
    
    public void setPortNumber(int portNumber) {
        this.portNumber = portNumber;
    }
    
    public void setActive(boolean active) {
        this.isActive = active;
    }
    
    // Connection management
    public void incrementConnections() {
        activeConnections.incrementAndGet();
    }
    
    public void decrementConnections() {
        activeConnections.decrementAndGet();
    }
    
    public void resetConnections() {
        activeConnections.set(0);
    }
}