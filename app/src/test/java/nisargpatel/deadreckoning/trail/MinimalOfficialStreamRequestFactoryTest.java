package nisargpatel.deadreckoning.trail;

import com.mentra.bluetoothsdk.StreamRequest;

import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class MinimalOfficialStreamRequestFactoryTest {

    @Test
    public void requestMatchesSmallestOfficialSdkPatternExactly() {
        StreamRequest request = MinimalOfficialStreamRequestFactory.create("minimal-test-1");

        assertEquals("rtmp://10.117.240.212:1935/live/mentra-live", request.getStreamUrl());
        assertEquals("minimal-test-1", request.getStreamId());
        assertFalse(request.getSound());
        assertNull(request.getAudio());
        assertNotNull(request.getVideo());
        assertEquals(Integer.valueOf(320), request.getVideo().getWidth());
        assertEquals(Integer.valueOf(180), request.getVideo().getHeight());
        assertEquals(Integer.valueOf(250_000), request.getVideo().getBitrate());
        assertEquals(Integer.valueOf(5), request.getVideo().getFps());

        Map<String, Object> video = (Map<String, Object>) request.toMap().get("video");
        assertNotNull(video);
        assertEquals(4, video.size());
        assertEquals(320, video.get("width"));
        assertEquals(180, video.get("height"));
        assertEquals(250_000, video.get("bitrate"));
        assertEquals(5, video.get("frameRate"));
    }
}
