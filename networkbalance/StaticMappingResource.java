package net.floodlightcontroller.networkbalance;

import java.io.IOException;
import java.util.Map;

import org.restlet.resource.Delete;
import org.restlet.resource.Get;
import org.restlet.resource.Post;
import org.restlet.resource.ServerResource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class StaticMappingResource extends ServerResource {
    
    @Get("json")
    public Map<String, String> retrieve() {
        INetworkBalanceService service = 
            (INetworkBalanceService) getContext().getAttributes()
            .get(INetworkBalanceService.class.getCanonicalName());
        return service.getStaticMappings();
    }
    
    @Post("json")
    public String createStaticMapping(String jsonInput) {
        if (jsonInput == null) {
            return "No input provided";
        }
        
        ObjectMapper mapper = new ObjectMapper();
        try {
            JsonNode root = mapper.readTree(jsonInput);
            
            String endpointName = root.get("endpointName").asText();
            String backendAddress = root.get("backendAddress").asText();
            
            INetworkBalanceService service = 
                (INetworkBalanceService) getContext().getAttributes()
                .get(INetworkBalanceService.class.getCanonicalName());
            
            if (service.setStaticMapping(endpointName, backendAddress)) {
                return "Static mapping created successfully";
            } else {
                return "Failed to create static mapping";
            }
            
        } catch (IOException e) {
            return "Error processing request";
        }
    }
    
    @Delete("json")
    public String removeStaticMapping(String jsonInput) {
        if (jsonInput == null) {
            return "No input provided";
        }
        
        ObjectMapper mapper = new ObjectMapper();
        try {
            JsonNode root = mapper.readTree(jsonInput);
            String endpointName = root.get("endpointName").asText();
            
            INetworkBalanceService service = 
                (INetworkBalanceService) getContext().getAttributes()
                .get(INetworkBalanceService.class.getCanonicalName());
            
            if (service.removeStaticMapping(endpointName)) {
                return "Static mapping removed successfully";
            } else {
                return "Failed to remove static mapping";
            }
            
        } catch (IOException e) {
            return "Error processing request";
        }
    }
}