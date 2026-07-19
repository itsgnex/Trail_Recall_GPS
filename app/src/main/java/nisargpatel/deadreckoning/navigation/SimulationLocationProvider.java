package nisargpatel.deadreckoning.navigation;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import nisargpatel.deadreckoning.model.Branch;
import nisargpatel.deadreckoning.model.DecisionPoint;
import nisargpatel.deadreckoning.util.GeoPathUtils;

public class SimulationLocationProvider implements LocationProvider {

    private static final long TICK_MILLIS = 250L;
    private static final double BASE_STEP_METERS = 1.5;

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = this::tick;
    private Consumer<NavigationLocation> callback;
    private List<GeoPoint> routePoints = new ArrayList<>();
    private List<GeoPoint> playbackPoints = new ArrayList<>();
    private List<Double> cumulativeDistances = new ArrayList<>();
    private List<DecisionPoint> decisionPoints = new ArrayList<>();
    private double distanceMeters;
    private int speedMultiplier = 1;
    private boolean playing;
    private boolean started;

    public SimulationLocationProvider(Context context) {
        this.context = context.getApplicationContext();
    }

    public void setRoute(List<GeoPoint> routePoints) {
        this.routePoints = routePoints != null ? new ArrayList<>(routePoints) : new ArrayList<>();
        this.playbackPoints = GeoPathUtils.interpolateRoute(this.routePoints, 2.0);
        rebuildDistanceTable();
        distanceMeters = 0;
    }

    public void setDecisionPoints(List<DecisionPoint> decisionPoints) {
        this.decisionPoints = decisionPoints != null ? new ArrayList<>(decisionPoints) : new ArrayList<>();
        this.decisionPoints.sort(Comparator.comparingDouble(DecisionPoint::getDistanceAlongRouteMeters));
    }

    public void setSpeedMultiplier(int speedMultiplier) {
        this.speedMultiplier = Math.max(1, speedMultiplier);
    }

    public int getSpeedMultiplier() {
        return speedMultiplier;
    }

    public String getSpeedLabel() {
        return String.format(Locale.US, "%dx", speedMultiplier);
    }

    public void play() {
        playing = true;
        if (started) {
            scheduleNextTick();
        }
    }

    public void pause() {
        playing = false;
        handler.removeCallbacks(ticker);
    }

    public void restart() {
        distanceMeters = 0;
        started = true;
        playing = true;
        emitCurrentLocation();
        scheduleNextTick();
    }

    public void stepOnce() {
        if (playbackPoints.isEmpty()) {
            return;
        }
        started = true;
        playing = false;
        distanceMeters = Math.min(totalDistance(), distanceMeters + BASE_STEP_METERS * speedMultiplier);
        emitCurrentLocation();
    }

    public void jumpToNextJunction() {
        if (decisionPoints.isEmpty()) {
            stepOnce();
            return;
        }

        double current = distanceMeters;
        for (DecisionPoint decisionPoint : decisionPoints) {
            if (decisionPoint.getDistanceAlongRouteMeters() > current + 1.0) {
                distanceMeters = Math.min(totalDistance(), decisionPoint.getDistanceAlongRouteMeters());
                emitCurrentLocation();
                return;
            }
        }
        stepOnce();
    }

    @Override
    public void start(Consumer<NavigationLocation> callback) {
        this.callback = callback;
        if (playbackPoints.isEmpty()) {
            setRoute(routePoints);
        }
        handler.removeCallbacks(ticker);
        started = true;
        playing = true;
        emitCurrentLocation();
        scheduleNextTick();
    }

    @Override
    public void stop() {
        pause();
    }

    private void scheduleNextTick() {
        handler.removeCallbacks(ticker);
        if (playing) {
            handler.postDelayed(ticker, TICK_MILLIS);
        }
    }

    private void tick() {
        if (!playing || playbackPoints.isEmpty()) {
            return;
        }

        distanceMeters = Math.min(totalDistance(), distanceMeters + BASE_STEP_METERS * speedMultiplier);
        emitCurrentLocation();
        if (distanceMeters < totalDistance()) {
            scheduleNextTick();
        } else {
            playing = false;
        }
    }

    private void emitCurrentLocation() {
        if (callback == null || playbackPoints.isEmpty()) {
            return;
        }

        GeoPoint point = pointAtDistance(distanceMeters);
        double bearing = bearingAtDistance(distanceMeters);
        callback.accept(new NavigationLocation(
                point.getLatitude(),
                point.getLongitude(),
                3f,
                bearing,
                1.4,
                System.currentTimeMillis(),
                true
        ));
    }

    private void rebuildDistanceTable() {
        cumulativeDistances = new ArrayList<>();
        if (playbackPoints.isEmpty()) {
            return;
        }

        cumulativeDistances.add(0.0);
        double total = 0;
        for (int i = 1; i < playbackPoints.size(); i++) {
            total += playbackPoints.get(i - 1).distanceToAsDouble(playbackPoints.get(i));
            cumulativeDistances.add(total);
        }
        distanceMeters = Math.min(distanceMeters, total);
    }

    private double totalDistance() {
        if (cumulativeDistances.isEmpty()) {
            return 0;
        }
        return cumulativeDistances.get(cumulativeDistances.size() - 1);
    }

    private GeoPoint pointAtDistance(double meters) {
        if (playbackPoints.isEmpty()) {
            return new GeoPoint(0, 0);
        }
        if (playbackPoints.size() == 1 || cumulativeDistances.size() < 2) {
            return playbackPoints.get(0);
        }
        if (meters <= 0) {
            return playbackPoints.get(0);
        }
        double total = totalDistance();
        if (meters >= total) {
            return playbackPoints.get(playbackPoints.size() - 1);
        }

        for (int i = 1; i < cumulativeDistances.size(); i++) {
            double endDistance = cumulativeDistances.get(i);
            if (meters <= endDistance) {
                double startDistance = cumulativeDistances.get(i - 1);
                double segmentMeters = endDistance - startDistance;
                double fraction = segmentMeters == 0 ? 0 : (meters - startDistance) / segmentMeters;
                GeoPoint start = playbackPoints.get(i - 1);
                GeoPoint end = playbackPoints.get(i);
                double lat = start.getLatitude() + (end.getLatitude() - start.getLatitude()) * fraction;
                double lon = start.getLongitude() + (end.getLongitude() - start.getLongitude()) * fraction;
                return new GeoPoint(lat, lon);
            }
        }
        return playbackPoints.get(playbackPoints.size() - 1);
    }

    private double bearingAtDistance(double meters) {
        if (playbackPoints.size() < 2) {
            return 0;
        }
        if (meters <= 0) {
            return GeoPathUtils.bearingBetween(playbackPoints.get(0), playbackPoints.get(1));
        }

        double total = totalDistance();
        if (meters >= total) {
            return GeoPathUtils.bearingBetween(
                    playbackPoints.get(playbackPoints.size() - 2),
                    playbackPoints.get(playbackPoints.size() - 1));
        }

        for (int i = 1; i < cumulativeDistances.size(); i++) {
            if (meters <= cumulativeDistances.get(i)) {
                return GeoPathUtils.bearingBetween(playbackPoints.get(i - 1), playbackPoints.get(i));
            }
        }
        return 0;
    }
}
