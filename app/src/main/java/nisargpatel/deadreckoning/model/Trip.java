package nisargpatel.deadreckoning.model;

import org.osmdroid.util.GeoPoint;
import nisargpatel.deadreckoning.model.DecisionPoint;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;

public class Trip {
    
    private String id;
    private String name;
    private long startTime;
    private long endTime;
    private double totalDistance;
    private int totalSteps;
    private double startLatitude;
    private double startLongitude;
    private double endLatitude;
    private double endLongitude;
    private List<GeoPoint> pathPoints;
    private List<Long> pathTimestamps;
    private List<Float> pathAccuracies;
    private List<Double> pathHeadings;
    private List<String> pathSources;
    private List<TurnEvent> turnEvents;
    private List<DecisionPoint> decisionPoints;
    private int osmCacheVersion;
    private String osmRawJson;
    private boolean isExported;
    
    public Trip() {
        this.id = UUID.randomUUID().toString();
        this.pathPoints = new ArrayList<>();
        this.pathTimestamps = new ArrayList<>();
        this.pathAccuracies = new ArrayList<>();
        this.pathHeadings = new ArrayList<>();
        this.pathSources = new ArrayList<>();
        this.turnEvents = new ArrayList<>();
        this.decisionPoints = new ArrayList<>();
        this.startTime = System.currentTimeMillis();
    }
    
    public Trip(String name) {
        this();
        this.name = name;
    }
    
    private void ensureListsInitialized() {
        if (pathPoints == null) pathPoints = new ArrayList<>();
        if (pathTimestamps == null) pathTimestamps = new ArrayList<>();
        if (pathAccuracies == null) pathAccuracies = new ArrayList<>();
        if (pathHeadings == null) pathHeadings = new ArrayList<>();
        if (pathSources == null) pathSources = new ArrayList<>();
        if (turnEvents == null) turnEvents = new ArrayList<>();
        if (decisionPoints == null) decisionPoints = new ArrayList<>();
    }
    
    public void addPoint(GeoPoint point) {
        addPoint(point, System.currentTimeMillis(), null, null, null);
    }

    public void addPoint(GeoPoint point, long timestampMillis, Float accuracyMeters,
                         Double headingDegrees, String source) {
        ensureListsInitialized();
        if (point != null) {
            pathPoints.add(point);
            pathTimestamps.add(timestampMillis);
            pathAccuracies.add(accuracyMeters);
            pathHeadings.add(headingDegrees);
            pathSources.add(source);
        }
    }
    
    public void addTurnEvent(TurnEvent event) {
        ensureListsInitialized();
        if (event != null) {
            turnEvents.add(event);
        }
    }
    
    public void finish() {
        ensureListsInitialized();
        recalculateMetricsFromPath();
        this.endTime = System.currentTimeMillis();
    }

    public void recalculateMetricsFromPath() {
        ensureListsInitialized();

        if (pathPoints.isEmpty()) {
            totalDistance = 0;
            return;
        }

        GeoPoint first = pathPoints.get(0);
        GeoPoint last = pathPoints.get(pathPoints.size() - 1);
        this.startLatitude = first.getLatitude();
        this.startLongitude = first.getLongitude();
        this.endLatitude = last.getLatitude();
        this.endLongitude = last.getLongitude();

        if (pathPoints.size() < 2) {
            totalDistance = 0;
            return;
        }

        double distance = 0;
        for (int i = 1; i < pathPoints.size(); i++) {
            distance += pathPoints.get(i - 1).distanceToAsDouble(pathPoints.get(i));
        }
        totalDistance = distance;
    }
    
    public long getDuration() {
        if (endTime > startTime) {
            return endTime - startTime;
        } else if (startTime > 0) {
            return System.currentTimeMillis() - startTime;
        }
        return 0;
    }
    
    public String getFormattedDuration() {
        long duration = getDuration();
        long seconds = duration / 1000;
        long minutes = seconds / 60;
        long hours = minutes / 60;
        
        if (hours > 0) {
            return String.format(Locale.US, "%dh %dm %ds", hours, minutes % 60, seconds % 60);
        } else if (minutes > 0) {
            return String.format(Locale.US, "%dm %ds", minutes, seconds % 60);
        } else {
            return String.format(Locale.US, "%ds", seconds);
        }
    }
    
    private long getTimestampForPoint(int index) {
        if (pathTimestamps != null && index < pathTimestamps.size()) {
            return pathTimestamps.get(index);
        }
        // Fallback for old data: estimate based on start time
        return startTime;
    }
    
    public String toCSV() {
        ensureListsInitialized();
        StringBuilder sb = new StringBuilder();
        sb.append("Trip ID,Name,Start Time,End Time,Duration,Distance (m),Steps,Start Lat,Start Lon,End Lat,End Lon\n");
        sb.append(String.format(Locale.US, "%s,%s,%d,%d,%s,%.2f,%d,%.6f,%.6f,%.6f,%.6f\n",
            id, name != null ? name : "", startTime, endTime, getFormattedDuration(), totalDistance, totalSteps,
            startLatitude, startLongitude, endLatitude, endLongitude));
        
        sb.append("\nPath Points\n");
        sb.append("Latitude,Longitude,Altitude,Time,Accuracy (m),Heading (deg),Source\n");
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        for (int i = 0; i < pathPoints.size(); i++) {
            GeoPoint point = pathPoints.get(i);
            long time = getTimestampForPoint(i);
            double altitude = !Double.isNaN(point.getAltitude()) ? point.getAltitude() : 0;
            Float accuracy = i < pathAccuracies.size() ? pathAccuracies.get(i) : null;
            Double heading = i < pathHeadings.size() ? pathHeadings.get(i) : null;
            String source = i < pathSources.size() && pathSources.get(i) != null ? pathSources.get(i) : "";
            sb.append(String.format(Locale.US, "%.6f,%.6f,%.2f,%s,%s,%s,%s\n",
                point.getLatitude(), point.getLongitude(), altitude, sdf.format(new Date(time)),
                accuracy != null ? String.format(Locale.US, "%.1f", accuracy) : "",
                heading != null ? String.format(Locale.US, "%.1f", heading) : "",
                source));
        }
        
        sb.append("\nTurn Events\n");
        sb.append("Turn Type,Heading Change,Step Count\n");
        for (TurnEvent event : turnEvents) {
            sb.append(String.format(Locale.US, "%s,%.1f,%d\n", 
                event.getType(), event.getHeadingChange(), event.getStepCount()));
        }
        
        return sb.toString();
    }
    
    public String toGPX() {
        ensureListsInitialized();
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<gpx version=\"1.1\" creator=\"DeadReckoningPro\" \n");
        sb.append("     xmlns=\"http://www.topografix.com/GPX/1/1\" \n");
        sb.append("     xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" \n");
        sb.append("     xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd\">\n");
        
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
        
        sb.append("  <metadata>\n");
        if (name != null && !name.isEmpty()) {
            sb.append(String.format("    <name>%s</name>\n", escapeXml(name)));
        }
        sb.append(String.format("    <time>%s</time>\n", sdf.format(new Date(startTime))));
        sb.append("  </metadata>\n");
        
        sb.append("  <trk>\n");
        String trkName = name != null && !name.isEmpty() ? name : "Trip " + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(startTime));
        sb.append(String.format("    <name>%s</name>\n", escapeXml(trkName)));
        sb.append("    <trkseg>\n");
        
        for (int i = 0; i < pathPoints.size(); i++) {
            GeoPoint point = pathPoints.get(i);
            long time = getTimestampForPoint(i);
            double lat = point.getLatitude();
            double lon = point.getLongitude();
            double ele = !Double.isNaN(point.getAltitude()) ? point.getAltitude() : 0.0;
            
            sb.append(String.format(Locale.US, "      <trkpt lat=\"%.6f\" lon=\"%.6f\">\n", lat, lon));
            sb.append(String.format(Locale.US, "        <ele>%.2f</ele>\n", ele));
            sb.append(String.format("        <time>%s</time>\n", sdf.format(new Date(time))));
            sb.append("      </trkpt>\n");
        }
        
        sb.append("    </trkseg>\n");
        sb.append("  </trk>\n");
        sb.append("</gpx>");
        
        return sb.toString();
    }
    
    private String escapeXml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                   .replace("<", "&lt;")
                   .replace(">", "&gt;")
                   .replace("\"", "&quot;")
                   .replace("'", "&apos;");
    }
    
    // Getters and Setters
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    
    public long getStartTime() { return startTime; }
    public void setStartTime(long startTime) { this.startTime = startTime; }
    
    public long getEndTime() { return endTime; }
    public void setEndTime(long endTime) { this.endTime = endTime; }
    
    public double getTotalDistance() { return totalDistance; }
    public void setTotalDistance(double totalDistance) { this.totalDistance = totalDistance; }
    
    public int getTotalSteps() { return totalSteps; }
    public void setTotalSteps(int totalSteps) { this.totalSteps = totalSteps; }
    
    public double getStartLatitude() { return startLatitude; }
    public void setStartLatitude(double lat) { this.startLatitude = lat; }
    
    public double getStartLongitude() { return startLongitude; }
    public void setStartLongitude(double lon) { this.startLongitude = lon; }
    
    public double getEndLatitude() { return endLatitude; }
    public void setEndLatitude(double lat) { this.endLatitude = lat; }
    
    public double getEndLongitude() { return endLongitude; }
    public void setEndLongitude(double lon) { this.endLongitude = lon; }
    
    public List<GeoPoint> getPathPoints() { 
        ensureListsInitialized();
        return pathPoints; 
    }
    public void setPathPoints(List<GeoPoint> pathPoints) { this.pathPoints = pathPoints; }

    public List<Long> getPathTimestamps() {
        ensureListsInitialized();
        return pathTimestamps;
    }

    public void setPathTimestamps(List<Long> pathTimestamps) {
        this.pathTimestamps = pathTimestamps;
    }

    public List<Float> getPathAccuracies() {
        ensureListsInitialized();
        return pathAccuracies;
    }

    public void setPathAccuracies(List<Float> pathAccuracies) {
        this.pathAccuracies = pathAccuracies;
    }

    public List<Double> getPathHeadings() {
        ensureListsInitialized();
        return pathHeadings;
    }

    public void setPathHeadings(List<Double> pathHeadings) {
        this.pathHeadings = pathHeadings;
    }

    public List<String> getPathSources() {
        ensureListsInitialized();
        return pathSources;
    }

    public void setPathSources(List<String> pathSources) {
        this.pathSources = pathSources;
    }

    /** Valid recorded path points only (no start/end chord fallback). */
    public List<GeoPoint> getRoutePoints() {
        ensureListsInitialized();
        List<GeoPoint> route = new ArrayList<>();
        if (pathPoints != null) {
            for (GeoPoint point : pathPoints) {
                if (point != null && isValidCoordinate(point.getLatitude(), point.getLongitude())) {
                    route.add(point);
                }
            }
        }
        return route;
    }

    public boolean hasNavigableRoute() {
        return getRoutePoints().size() >= 2;
    }

    private static boolean isValidCoordinate(double latitude, double longitude) {
        return latitude >= -90 && latitude <= 90
                && longitude >= -180 && longitude <= 180
                && !(latitude == 0 && longitude == 0);
    }
    
    public List<TurnEvent> getTurnEvents() { 
        ensureListsInitialized();
        return turnEvents; 
    }
    public void setTurnEvents(List<TurnEvent> turnEvents) { this.turnEvents = turnEvents; }

    public List<DecisionPoint> getDecisionPoints() {
        ensureListsInitialized();
        return decisionPoints;
    }

    public void setDecisionPoints(List<DecisionPoint> decisionPoints) {
        this.decisionPoints = decisionPoints;
    }

    public int getOsmCacheVersion() {
        return osmCacheVersion;
    }

    public void setOsmCacheVersion(int osmCacheVersion) {
        this.osmCacheVersion = osmCacheVersion;
    }

    public String getOsmRawJson() {
        return osmRawJson;
    }

    public void setOsmRawJson(String osmRawJson) {
        this.osmRawJson = osmRawJson;
    }
    
    public boolean isExported() { return isExported; }
    public void setExported(boolean exported) { isExported = exported; }
}
