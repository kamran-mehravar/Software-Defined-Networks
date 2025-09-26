package net.floodlightcontroller.networkbalance;

import java.io.IOException;
import java.util.Map;

import org.restlet.resource.Delete;
import org.restlet.resource.Get;
import org.restlet.resource.Post;
import org.restlet.resource.Put;
import org.restlet.resource.ServerResource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class NodeResource extends ServerResource {
    
    @Get("json")
    public Map<String, Object> retrieve() {
        INetworkBalanceService service =
            (INetworkBalanceService) getContext().getAttributes()
            .get(INetworkBalanceService.class.getCanonicalName());
        return service.getBackendNodes();
    }
    
    @Delete("json")
    public String removeNode(String jsonInput) {
        if (jsonInput == null || jsonInput.trim().isEmpty()) {
            return "{\"ok\":false,\"error\":\"No input provided\"}";
        }

        ObjectMapper mapper = new ObjectMapper();
        try {
            JsonNode root = mapper.readTree(jsonInput);
            if (root.get("address") == null || root.get("address").asText().trim().isEmpty()) {
                return "{\"ok\":false,\"error\":\"Missing 'address'\"}";
            }
            String address = root.get("address").asText().trim();

            INetworkBalanceService service =
                (INetworkBalanceService) getContext().getAttributes()
                    .get(INetworkBalanceService.class.getCanonicalName());

            if (service == null) {
                return "{\"ok\":false,\"error\":\"Service unavailable\"}";
            }

            boolean removed = service.removeBackendNode(address);
            if (removed) {
                return "{\"ok\":true,\"message\":\"Backend node removed\",\"address\":\"" + address + "\"}";
            } else {
                return "{\"ok\":false,\"error\":\"Backend node not found\",\"address\":\"" + address + "\"}";
            }

        } catch (IOException e) {
            e.printStackTrace();
            return "{\"ok\":false,\"error\":\"Invalid JSON\"}";
        }
    }

    
    @Put("json")
    @Post("json")
    public String createNode(String jsonInput) {
        if (jsonInput == null) {
            return "No input provided";
        }
        
        ObjectMapper mapper = new ObjectMapper();
        try {
            JsonNode root = mapper.readTree(jsonInput);
            
            int portNumber = Integer.parseInt(root.get("portNumber").asText());
            String address = root.get("address").asText();
            String macAddress = root.get("macAddress").asText();
            
            INetworkBalanceService service = 
                (INetworkBalanceService) getContext().getAttributes()
                .get(INetworkBalanceService.class.getCanonicalName());
            
            if (service.addBackendNode(address, macAddress, portNumber)) {
                return "Backend node created successfully";
            } else {
                return "Failed to create backend node";
            }
            
        } catch (IOException e) {
            e.printStackTrace();
            return "Error processing node creation request";
        }
    }
}