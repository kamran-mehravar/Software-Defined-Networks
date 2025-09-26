package net.floodlightcontroller.networkbalance;

import java.io.IOException;

import org.restlet.resource.Post;
import org.restlet.resource.ServerResource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class StrategyConfigResource extends ServerResource {
    
    @Post("json")
    public String updateStrategy(String jsonInput) {
        if (jsonInput == null) {
            return "No input provided";
        }
        
        ObjectMapper mapper = new ObjectMapper();
        try {
            JsonNode root = mapper.readTree(jsonInput);
            
            // Get the strategy field
            String newStrategy = root.get("strategy").asText();
            
            INetworkBalanceService service = 
                (INetworkBalanceService) getContext().getAttributes()
                .get(INetworkBalanceService.class.getCanonicalName());
            
            if (service.setStrategy(newStrategy)) {
                return "Strategy updated successfully";
            } else {
                return "Failed to update strategy";
            }
            
        } catch (IOException e) {
            e.printStackTrace();
            return "Error processing strategy update";
        }
    }
}