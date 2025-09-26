package net.floodlightcontroller.networkbalance;

import java.io.IOException;
import java.util.Map;

import org.restlet.resource.Delete;
import org.restlet.resource.Get;
import org.restlet.resource.Post;
import org.restlet.resource.ServerResource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class EndpointResource extends ServerResource {
    
    @Get("json")
    public Map<String, Object> retrieve() {
        INetworkBalanceService service = 
            (INetworkBalanceService) getContext().getAttributes()
            .get(INetworkBalanceService.class.getCanonicalName());
        return service.getEndpoints();
    }
    
    @Post("json")
    public String createEndpoint(String jsonInput) {
        if (jsonInput == null) {
            return "No input provided";
        }
        
        ObjectMapper mapper = new ObjectMapper();
        try {
            JsonNode root = mapper.readTree(jsonInput);
            
            String name = root.get("name").asText();
            String address = root.get("address").asText();
            String mac = root.get("mac").asText();
            
            INetworkBalanceService service = 
                (INetworkBalanceService) getContext().getAttributes()
                .get(INetworkBalanceService.class.getCanonicalName());
            
            if (service.addVirtualEndpoint(name, address, mac)) {
                return "Endpoint created successfully";
            } else {
                return "Failed to create endpoint";
            }
            
        } catch (IOException e) {
            e.printStackTrace();
            return "Error processing request";
        }
    }
    
    @Delete("json")
    public String removeEndpoint(String jsonInput) {
        if (jsonInput == null) {
            return "No input provided";
        }
        
        ObjectMapper mapper = new ObjectMapper();
        try {
            JsonNode root = mapper.readTree(jsonInput);
            String name = root.get("name").asText();
            
            INetworkBalanceService service = 
                (INetworkBalanceService) getContext().getAttributes()
                .get(INetworkBalanceService.class.getCanonicalName());
            
            if (service.removeVirtualEndpoint(name)) {
                return "Endpoint removed successfully";
            } else {
                return "Failed to remove endpoint";
            }
            
        } catch (IOException e) {
            e.printStackTrace();
            return "Error processing request";
        }
    }
}