package nisargpatel.deadreckoning.trail;

import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class SafeReflectionDumperTest {

    @Test
    public void rawCallbackFieldsAreLoggedSafelyWhenGetterThrows() {
        String dump = SafeReflectionDumper.dump(new ThrowingCallback());

        assertTrue(dump.contains("class=" + ThrowingCallback.class.getName()));
        assertTrue(dump.contains("getState=STREAMING"));
        assertTrue(dump.contains("getBroken=<IllegalStateException: broken>"));
        assertTrue(dump.contains("privateValue=secret"));
    }

    private static final class ThrowingCallback {
        private final String privateValue = "secret";

        public String getState() {
            return "STREAMING";
        }

        public String getBroken() {
            throw new IllegalStateException("broken");
        }
    }
}
