package nisargpatel.deadreckoning.navigation;

import java.util.function.Consumer;

public interface LocationProvider {

    void start(Consumer<NavigationLocation> callback);

    void stop();
}
