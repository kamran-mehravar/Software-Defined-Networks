package net.floodlightcontroller.networkbalance;

import java.io.IOException;

import org.restlet.resource.Post;
import org.restlet.resource.ServerResource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class ThresholdConfigResource extends ServerResource {
    
    @Post("json")
    public String updateThreshold(String jsonInput) {
        if (jsonInput == null) {
            return "No input provided";
        }
        
        ObjectMapper mapper = new ObjectMapper();
        try {
            JsonNode root = mapper.readTree(jsonInput);
            
            // Get the ruleTimeout field
            int newTimeout = Integer.parseInt(root.get("ruleTimeout").asText());
            
            INetworkBalanceService service = 
                (INetworkBalanceService) getContext().getAttributes()
                .get(INetworkBalanceService.class.getCanonicalName());
            
            if (service.setRequestThreshold(newTimeout)) {
                return "Timeout threshold updated successfully";
            } else {
                return "Failed to update timeout threshold";
            }
            
        } catch (IOException e) {
            e.printStackTrace();
            return "Error processing threshold update";
        }
    }
}