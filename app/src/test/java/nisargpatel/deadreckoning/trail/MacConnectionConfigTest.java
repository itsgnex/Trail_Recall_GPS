package nisargpatel.deadreckoning.trail;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class MacConnectionConfigTest {

    @Test
    public void legacyHotspotMacAddressesMigrateToCurrentWifiMac() {
        assertEquals("10.117.240.212", MacConnectionConfig.migrateLegacyHost("10.117.240.212"));
        assertEquals("10.117.240.212", MacConnectionConfig.migrateLegacyHost("10.117.240.233"));
    }

    @Test
    public void currentAndCustomHostsArePreserved() {
        assertEquals("10.117.240.212", MacConnectionConfig.migrateLegacyHost("10.117.240.212"));
        assertEquals("192.168.0.50", MacConnectionConfig.migrateLegacyHost("192.168.0.50"));
    }
}
