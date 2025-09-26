package net.floodlightcontroller.networkbalance;

import java.io.IOException;

import org.restlet.resource.Get;
import org.restlet.resource.Post;
import org.restlet.resource.ServerResource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class ConsecutiveNConfigResource extends ServerResource {
    
    @Get("json")
    public String getCurrentN() {
        INetworkBalanceService service = 
            (INetworkBalanceService) getContext().getAttributes()
            .get(INetworkBalanceService.class.getCanonicalName());
        
        // Get the current N value directly
        int currentN = service.getConsecutiveN();
        
        return "{\"consecutiveN\": " + currentN + ", \"description\": \"Number of consecutive requests before rotating to next backend\"}";
    }
    
    @Post("json")
    public String updateConsecutiveN(String jsonInput) {
        if (jsonInput == null) {
            return "{\"error\": \"No input provided\"}";
        }
        
        ObjectMapper mapper = new ObjectMapper();
        try {
            JsonNode root = mapper.readTree(jsonInput);
            
            // Accept either 'n' or 'consecutiveN' as field name
            int newN = 0;
            if (root.has("n")) {
                newN = root.get("n").asInt();
            } else if (root.has("consecutiveN")) {
                newN = root.get("consecutiveN").asInt();
            } else {
                return "{\"error\": \"Missing required field: 'n' or 'consecutiveN'\"}";
            }
            
            INetworkBalanceService service = 
                (INetworkBalanceService) getContext().getAttributes()
                .get(INetworkBalanceService.class.getCanonicalName());
            
            if (service.setRequestThreshold(newN)) {
                return "{\"success\": true, \"message\": \"Consecutive N updated to " + newN + "\"}";
            } else {
                return "{\"success\": false, \"message\": \"Failed to update consecutive N. Value must be > 0\"}";
            }
            
        } catch (IOException e) {
            e.printStackTrace();
            return "{\"error\": \"Error processing request: " + e.getMessage() + "\"}";
        }
    }
}