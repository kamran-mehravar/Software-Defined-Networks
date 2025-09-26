package net.floodlightcontroller.networkbalance;

import java.util.Map;

import org.restlet.resource.Get;
import org.restlet.resource.ServerResource;

public class StatsResource extends ServerResource {
    
    @Get("json")
    public Map<String, Object> retrieve() {
        INetworkBalanceService service =
            (INetworkBalanceService) getContext().getAttributes()
            .get(INetworkBalanceService.class.getCanonicalName());
        return service.getStatistics();
    }
}