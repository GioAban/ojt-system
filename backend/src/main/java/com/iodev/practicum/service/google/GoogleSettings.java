package com.iodev.practicum.service.google;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Switch ng "Continue with Google". Naka-OFF hangga't walang GOOGLE_CLIENT_ID sa .env, kaya walang nagbabago
 * pagka-deploy. GOOGLE_SIGNIN_ENABLED=false = pinapatay kahit may client id (hindi na kailangang burahin ito).
 * Ang client id ay hindi lihim (nasa page ito ng Google button), pero nasa .env pa rin at hindi sa code.
 */
@Component
public class GoogleSettings {

    private final String clientId;
    private final boolean switchOn;
    private final int ticketMinutes;

    public GoogleSettings(@Value("${app.google.client-id:}") String clientId,
                          @Value("${app.google.enabled:true}") boolean switchOn,
                          @Value("${app.google.ticket-minutes:15}") int ticketMinutes) {
        this.clientId = clientId == null ? "" : clientId.trim();
        this.switchOn = switchOn;
        this.ticketMinutes = Math.max(1, Math.min(ticketMinutes, 60));
    }

    public boolean isEnabled() {
        return switchOn && !clientId.isEmpty();
    }

    /** Ang client id kapag naka-on; null kapag naka-off (para sa /api/public/client-config) */
    public String publicClientId() {
        return isEnabled() ? clientId : null;
    }

    public String getClientId() { return clientId; }

    public int getTicketMinutes() { return ticketMinutes; }
}
