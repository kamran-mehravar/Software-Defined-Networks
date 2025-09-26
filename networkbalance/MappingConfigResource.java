package net.floodlightcontroller.networkbalance;

import java.io.IOException;

import org.restlet.resource.Post;
import org.restlet.resource.ServerResource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class MappingConfigResource extends ServerResource {
    
    @Post("json")
    public String configureMappingMode(String jsonInput) {
        if (jsonInput == null) {
            return "No input provided";
        }
        
        ObjectMapper mapper = new ObjectMapper();
        boolean result = false;
        
        try {
            JsonNode root = mapper.readTree(jsonInput);
            
            boolean enabled = Boolean.parseBoolean(root.get("enable").asText());
            INetworkBalanceService service = 
                (INetworkBalanceService) getContext().getAttributes()
                .get(INetworkBalanceService.class.getCanonicalName());
            
            if (enabled) {
                if (root.has("name") && root.has("targetAddress")) {
                    String name = root.get("name").asText();
                    String targetAddress = root.get("targetAddress").asText();
                    
                    // You would implement endpoint-to-specific-node mapping here
                    // This would require extending your service interface
                    result = true; // Placeholder
                } else {
                    return "Operation failed, missing required fields";
                }
            } else {
                String name = root.get("name").asText();
                // Reset endpoint to use dynamic balancing
                result = true; // Placeholder
            }
            
        } catch (IOException e) {
            e.printStackTrace();
            return "Error processing mapping configuration";
        }
        
        if (result) {
            return "Mapping configuration updated successfully";
        }
        
        return "Mapping configuration failed";
    }
}