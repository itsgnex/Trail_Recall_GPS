package nisargpatel.deadreckoning.trail;

import com.mentra.bluetoothsdk.StreamRequest;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class MentraStreamRequestFactoryTest {

    @Test
    public void videoOnlyRequestExplicitlyEnablesVideo() {
        StreamRequest request = MentraStreamRequestFactory.videoOnly("rtmp://host/live/key", "video-only");

        assertFalse(request.getSound());
        assertNotNull(request.getVideo());
        assertNull(request.getAudio());
        assertTrue(request.toMap().containsKey("video"));
    }

    @Test
    public void normalRequestUsesSingleVideoOnlyProfile() {
        StreamRequest request = MentraStreamRequestFactory.normal("rtmp://host/live/key", "normal");

        assertFalse(request.getSound());
        assertNotNull(request.getVideo());
        assertNull(request.getAudio());
        assertEquals(Integer.valueOf(320), request.getVideo().getWidth());
        assertEquals(Integer.valueOf(180), request.getVideo().getHeight());
        assertEquals(Integer.valueOf(5), request.getVideo().getFps());
        assertEquals(Integer.valueOf(250_000), request.getVideo().getBitrate());
    }
}
