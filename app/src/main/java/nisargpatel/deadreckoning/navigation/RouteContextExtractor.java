package nisargpatel.deadreckoning.navigation;

import com.google.gson.Gson;

import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import nisargpatel.deadreckoning.model.RouteBoundingBox;
import nisargpatel.deadreckoning.model.RouteContextDescription;
import nisargpatel.deadreckoning.model.RouteContextFeature;
import nisargpatel.deadreckoning.model.RouteContextFeature.FeatureType;
import nisargpatel.deadreckoning.model.RouteContextFeature.RelationToRoute;
import nisargpatel.deadreckoning.storage.DeveloperRouteStorage;
import nisargpatel.deadreckoning.util.GeoPathUtils;

public class RouteContextExtractor {

    public static final double BESIDE_DISTANCE_METERS = 10.0;
    public static final double NEAR_DISTANCE_METERS = 25.0;
    public static final int MAX_USEFUL_FEATURES = 5;

    private final Gson gson = new Gson();

    public RouteContextDescription extract(List<GeoPoint> routePath,
                                           String semanticOsmJson,
                                           List<GeoPoint> savedRoutePoints,
                                           GeoPoint startLocation,
                                           GeoPoint reconnectPoint) {
        RouteContextDescription description = new RouteContextDescription();
        description.setRouteDistanceMeters(DeveloperRouteStorage.routeDistanceMeters(routePath));
        if (routePath == null || routePath.size() < 2 || semanticOsmJson == null || semanticOsmJson.isEmpty()) {
            description.setDataCoverageStatus(RouteContextDescription.DataCoverageStatus.NO_SEMANTIC_DATA);
            description.setSummaryText("Detailed landmark information is unavailable for part of the route.");
            return description;
        }

        ParsedOsm parsed = parse(semanticOsmJson);
        List<RouteContextFeature> matched = new ArrayList<>();
        int semanticCount = 0;
        int ignoredCount = 0;
        for (OsmFeature osmFeature : parsed.features) {
            FeatureType type = featureType(osmFeature.tags);
            if (type == FeatureType.UNKNOWN) {
                ignoredCount++;
                continue;
            }
            semanticCount++;
            RouteContextFeature feature = matchFeature(routePath, osmFeature, type);
            if (feature == null) {
                ignoredCount++;
                continue;
            }
            matched.add(feature);
        }

        matched = dedupeAndLimit(matched);
        if (reconnectPoint != null) {
            RouteContextFeature reconnect = new RouteContextFeature();
            reconnect.setFeatureId("reconnect:saved-route");
            reconnect.setFeatureType(FeatureType.TRAIL);
            reconnect.setRelationToRoute(RelationToRoute.RECONNECTS_TO_SAVED_ROUTE);
            reconnect.setStartProgressMeters(progressForPoint(routePath, reconnectPoint));
            reconnect.setEndProgressMeters(reconnect.getStartProgressMeters());
            reconnect.setNearestDistanceMeters(0);
            reconnect.setConfidence(1.0);
            matched.add(reconnect);
        }
        matched.sort((a, b) -> Double.compare(a.getStartProgressMeters(), b.getStartProgressMeters()));

        description.setFeatures(matched);
        description.setSemanticFeatureCount(semanticCount);
        description.setMatchedFeatureCount(matched.size());
        description.setIgnoredFeatureCount(ignoredCount);
        description.setDataCoverageStatus(semanticCount == 0
                ? RouteContextDescription.DataCoverageStatus.NO_SEMANTIC_DATA
                : RouteContextDescription.DataCoverageStatus.AVAILABLE);
        description.setSummaryText(summaryFor(matched));
        return description;
    }

    public List<String> bulletLines(RouteContextDescription description) {
        if (description == null || description.getFeatures().isEmpty()) {
            return Collections.singletonList("Detailed landmark information is unavailable for part of the route.");
        }
        List<String> lines = new ArrayList<>();
        for (RouteContextFeature feature : description.getFeatures()) {
            lines.add(capitalize(phraseFor(feature)));
        }
        return lines;
    }

    private RouteContextFeature matchFeature(List<GeoPoint> routePath, OsmFeature osmFeature, FeatureType type) {
        if (osmFeature.points.isEmpty()) {
            return null;
        }
        boolean polygon = isPolygon(osmFeature);
        boolean intersects = polygon ? routeIntersectsPolygon(routePath, osmFeature.points)
                : routeIntersectsLine(routePath, osmFeature.points);
        ClosestMatch closest = closestMatch(routePath, osmFeature.points);
        double[] span = progressSpan(routePath, osmFeature.points);
        RelationToRoute relation = relationFor(type, polygon, intersects, closest.distanceMeters);
        if (relation == null) {
            return null;
        }
        RouteContextFeature feature = new RouteContextFeature();
        feature.setFeatureId(osmFeature.type + "/" + osmFeature.id);
        feature.setFeatureType(type);
        feature.setName(cleanName(osmFeature.tags.get("name")));
        feature.setRelationToRoute(relation);
        feature.setStartProgressMeters(span[0]);
        feature.setEndProgressMeters(span[1]);
        feature.setNearestDistanceMeters(closest.distanceMeters);
        feature.setConfidence(intersects ? 1.0 : closest.distanceMeters <= BESIDE_DISTANCE_METERS ? 0.85 : 0.65);
        feature.setSourceTags(osmFeature.tags);
        return feature;
    }

    private RelationToRoute relationFor(FeatureType type, boolean polygon, boolean intersects, double distanceMeters) {
        if (type == FeatureType.TRAIL || type == FeatureType.FOOTPATH || type == FeatureType.STAIRS
                || type == FeatureType.PEDESTRIAN_AREA) {
            if (intersects || distanceMeters <= BESIDE_DISTANCE_METERS) {
                return RelationToRoute.ON_ROUTE;
            }
        }
        if (type == FeatureType.ROAD || type == FeatureType.SERVICE_ROAD || type == FeatureType.STREAM) {
            if (intersects) {
                return RelationToRoute.CROSSES;
            }
        }
        if (polygon && intersects) {
            return RelationToRoute.THROUGH;
        }
        if (distanceMeters <= BESIDE_DISTANCE_METERS) {
            return RelationToRoute.BESIDE;
        }
        if (distanceMeters <= NEAR_DISTANCE_METERS) {
            return RelationToRoute.NEAR;
        }
        return null;
    }

    private List<RouteContextFeature> dedupeAndLimit(List<RouteContextFeature> input) {
        List<RouteContextFeature> ordered = new ArrayList<>(input);
        ordered.sort((a, b) -> Double.compare(score(b), score(a)));
        Map<String, RouteContextFeature> byKey = new LinkedHashMap<>();
        for (RouteContextFeature feature : ordered) {
            String key = dedupeKey(feature);
            RouteContextFeature existing = byKey.get(key);
            if (existing == null || feature.getNearestDistanceMeters() < existing.getNearestDistanceMeters()) {
                byKey.put(key, feature);
            }
        }

        List<RouteContextFeature> merged = new ArrayList<>(byKey.values());
        merged.sort((a, b) -> Double.compare(a.getStartProgressMeters(), b.getStartProgressMeters()));
        for (int i = merged.size() - 1; i > 0; i--) {
            RouteContextFeature current = merged.get(i);
            RouteContextFeature previous = merged.get(i - 1);
            if (isPathLike(current) && isPathLike(previous)
                    && current.getStartProgressMeters() - previous.getEndProgressMeters() <= 35.0) {
                previous.setEndProgressMeters(Math.max(previous.getEndProgressMeters(), current.getEndProgressMeters()));
                previous.setNearestDistanceMeters(Math.min(previous.getNearestDistanceMeters(), current.getNearestDistanceMeters()));
                merged.remove(i);
            }
        }

        merged.sort((a, b) -> Double.compare(score(b), score(a)));
        if (merged.size() > MAX_USEFUL_FEATURES) {
            merged = new ArrayList<>(merged.subList(0, MAX_USEFUL_FEATURES));
        }
        merged.sort((a, b) -> Double.compare(a.getStartProgressMeters(), b.getStartProgressMeters()));
        return merged;
    }

    private double score(RouteContextFeature feature) {
        double score = 100.0 - feature.getNearestDistanceMeters();
        if (feature.getName() != null && !feature.getName().isEmpty()) {
            score += 20.0;
        }
        if (feature.getRelationToRoute() == RelationToRoute.THROUGH || feature.getRelationToRoute() == RelationToRoute.ON_ROUTE
                || feature.getRelationToRoute() == RelationToRoute.CROSSES) {
            score += 25.0;
        }
        if (feature.getFeatureType() == FeatureType.ROAD && feature.getName() == null) {
            score -= 25.0;
        }
        return score;
    }

    private String dedupeKey(RouteContextFeature feature) {
        if (feature.getFeatureId() != null) {
            return feature.getFeatureId();
        }
        return feature.getFeatureType() + ":" + feature.getName() + ":"
                + Math.round(feature.getStartProgressMeters() / 25.0);
    }

    private boolean isPathLike(RouteContextFeature feature) {
        return feature.getFeatureType() == FeatureType.TRAIL || feature.getFeatureType() == FeatureType.FOOTPATH
                || feature.getFeatureType() == FeatureType.STAIRS;
    }

    private String summaryFor(List<RouteContextFeature> features) {
        if (features == null || features.isEmpty()) {
            return "Detailed landmark information is unavailable for part of the route.";
        }
        List<String> phrases = new ArrayList<>();
        for (RouteContextFeature feature : features) {
            phrases.add(phraseFor(feature));
        }
        if (phrases.size() == 1) {
            return capitalize(phrases.get(0)) + ".";
        }
        if (phrases.size() == 2) {
            return capitalize(phrases.get(0)) + " and " + phrases.get(1) + ".";
        }
        StringBuilder text = new StringBuilder(capitalize(phrases.get(0)));
        for (int i = 1; i < phrases.size(); i++) {
            text.append(i == phrases.size() - 1 ? ", and " : ", ");
            text.append(phrases.get(i));
        }
        return text.append(".").toString();
    }

    private String phraseFor(RouteContextFeature feature) {
        if (feature.getRelationToRoute() == RelationToRoute.RECONNECTS_TO_SAVED_ROUTE) {
            return "reconnect with your saved route";
        }
        String label = labelFor(feature);
        switch (feature.getRelationToRoute()) {
            case ON_ROUTE:
                return "follow " + label;
            case THROUGH:
                return "pass through " + label;
            case CROSSES:
                return "cross " + label;
            case BESIDE:
                return "continue beside " + label;
            case NEAR:
                return "pass near " + label;
            case APPROACHES:
                return "approach " + label;
            default:
                return "pass near " + label;
        }
    }

    private String labelFor(RouteContextFeature feature) {
        if (feature.getName() != null && !feature.getName().isEmpty()) {
            return feature.getName();
        }
        switch (feature.getFeatureType()) {
            case TRAIL:
                return "the trail";
            case FOOTPATH:
                return "the footpath";
            case PARKING_AREA:
                return "a parking area";
            case ROAD:
                return "a road";
            case SERVICE_ROAD:
                return "a service road";
            case BUILDING:
                return "a building";
            case SPORTS_FIELD:
                return "a sports field";
            case PARK:
                return "a park";
            case BRIDGE:
                return "a bridge";
            case STAIRS:
                return "the stairs";
            case STREAM:
                return "a stream";
            case ENTRANCE:
                return "an entrance";
            case PEDESTRIAN_AREA:
                return "a pedestrian area";
            default:
                return "a mapped feature";
        }
    }

    private FeatureType featureType(Map<String, String> tags) {
        if (tags == null || tags.isEmpty()) {
            return FeatureType.UNKNOWN;
        }
        String highway = tags.get("highway");
        if ("path".equals(highway) || "track".equals(highway)) {
            return FeatureType.TRAIL;
        }
        if ("footway".equals(highway)) {
            return FeatureType.FOOTPATH;
        }
        if ("steps".equals(highway)) {
            return FeatureType.STAIRS;
        }
        if ("pedestrian".equals(highway)) {
            return "yes".equals(tags.get("area")) ? FeatureType.PEDESTRIAN_AREA : FeatureType.FOOTPATH;
        }
        if ("service".equals(highway)) {
            return FeatureType.SERVICE_ROAD;
        }
        if ("residential".equals(highway) || "tertiary".equals(highway)
                || "secondary".equals(highway) || "primary".equals(highway)) {
            return FeatureType.ROAD;
        }
        if ("parking".equals(tags.get("amenity")) || tags.containsKey("parking")) {
            return FeatureType.PARKING_AREA;
        }
        String leisure = tags.get("leisure");
        if ("pitch".equals(leisure) || "sports_centre".equals(leisure) || "track".equals(leisure)) {
            return FeatureType.SPORTS_FIELD;
        }
        if ("park".equals(leisure) || "recreation_ground".equals(tags.get("landuse")) || "grass".equals(tags.get("landuse"))) {
            return FeatureType.PARK;
        }
        if (tags.containsKey("building")) {
            return FeatureType.BUILDING;
        }
        if ("yes".equals(tags.get("bridge")) || "bridge".equals(tags.get("man_made"))) {
            return FeatureType.BRIDGE;
        }
        if ("stream".equals(tags.get("waterway")) || "river".equals(tags.get("waterway"))
                || "water".equals(tags.get("natural"))) {
            return FeatureType.STREAM;
        }
        if (tags.containsKey("entrance") || "gate".equals(tags.get("barrier"))) {
            return FeatureType.ENTRANCE;
        }
        return FeatureType.UNKNOWN;
    }

    private ParsedOsm parse(String rawJson) {
        ParsedOsm parsed = new ParsedOsm();
        try {
            OverpassResponse response = gson.fromJson(rawJson, OverpassResponse.class);
            if (response == null || response.elements == null) {
                return parsed;
            }
            for (OverpassElement element : response.elements) {
                if (element == null || element.type == null) {
                    continue;
                }
                if ("node".equals(element.type) && element.lat != null && element.lon != null) {
                    parsed.nodes.put(element.id, new GeoPoint(element.lat, element.lon));
                    if (element.tags != null && !element.tags.isEmpty()) {
                        OsmFeature feature = new OsmFeature();
                        feature.type = element.type;
                        feature.id = element.id;
                        feature.tags = element.tags;
                        feature.points.add(new GeoPoint(element.lat, element.lon));
                        parsed.features.add(feature);
                    }
                }
            }
            for (OverpassElement element : response.elements) {
                if (element == null || !"way".equals(element.type) || element.nodes == null) {
                    continue;
                }
                OsmFeature feature = new OsmFeature();
                feature.type = element.type;
                feature.id = element.id;
                feature.tags = element.tags != null ? element.tags : new HashMap<>();
                for (Long nodeId : element.nodes) {
                    GeoPoint point = parsed.nodes.get(nodeId);
                    if (point != null) {
                        feature.points.add(point);
                    }
                }
                if (!feature.points.isEmpty()) {
                    parsed.features.add(feature);
                }
            }
        } catch (RuntimeException ignored) {
        }
        return parsed;
    }

    private ClosestMatch closestMatch(List<GeoPoint> route, List<GeoPoint> feature) {
        ClosestMatch best = new ClosestMatch();
        double[] cumulative = cumulativeDistances(route);
        for (GeoPoint point : feature) {
            double progress = progressForPoint(route, cumulative, point);
            GeoPoint routePoint = pointAtProgress(route, cumulative, progress);
            double distance = point.distanceToAsDouble(routePoint);
            if (distance < best.distanceMeters) {
                best.distanceMeters = distance;
                best.progressMeters = progress;
            }
        }
        for (GeoPoint routePoint : route) {
            for (int i = 1; i < feature.size(); i++) {
                GeoPoint projected = GeoPathUtils.projectPointToSegment(routePoint, feature.get(i - 1), feature.get(i));
                double distance = routePoint.distanceToAsDouble(projected);
                if (distance < best.distanceMeters) {
                    best.distanceMeters = distance;
                    best.progressMeters = progressForPoint(route, cumulative, routePoint);
                }
            }
        }
        return best;
    }

    private boolean routeIntersectsPolygon(List<GeoPoint> route, List<GeoPoint> polygon) {
        if (polygon.size() < 3) {
            return false;
        }
        for (GeoPoint routePoint : route) {
            if (pointInsidePolygon(routePoint, polygon)) {
                return true;
            }
        }
        return routeIntersectsLine(route, closed(polygon));
    }

    private boolean routeIntersectsLine(List<GeoPoint> route, List<GeoPoint> line) {
        for (int i = 1; i < route.size(); i++) {
            for (int j = 1; j < line.size(); j++) {
                if (segmentsIntersect(route.get(i - 1), route.get(i), line.get(j - 1), line.get(j))) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean pointInsidePolygon(GeoPoint point, List<GeoPoint> polygon) {
        boolean inside = false;
        for (int i = 0, j = polygon.size() - 1; i < polygon.size(); j = i++) {
            double yi = polygon.get(i).getLatitude();
            double yj = polygon.get(j).getLatitude();
            double xi = polygon.get(i).getLongitude();
            double xj = polygon.get(j).getLongitude();
            boolean intersect = ((yi > point.getLatitude()) != (yj > point.getLatitude()))
                    && (point.getLongitude() < (xj - xi) * (point.getLatitude() - yi) / (yj - yi + 0.0) + xi);
            if (intersect) {
                inside = !inside;
            }
        }
        return inside;
    }

    private boolean segmentsIntersect(GeoPoint a, GeoPoint b, GeoPoint c, GeoPoint d) {
        double o1 = orientation(a, b, c);
        double o2 = orientation(a, b, d);
        double o3 = orientation(c, d, a);
        double o4 = orientation(c, d, b);
        return o1 * o2 < 0 && o3 * o4 < 0;
    }

    private double orientation(GeoPoint a, GeoPoint b, GeoPoint c) {
        return (b.getLongitude() - a.getLongitude()) * (c.getLatitude() - a.getLatitude())
                - (b.getLatitude() - a.getLatitude()) * (c.getLongitude() - a.getLongitude());
    }

    private boolean isPolygon(OsmFeature feature) {
        return feature.points.size() > 3 && feature.points.get(0).distanceToAsDouble(feature.points.get(feature.points.size() - 1)) < 1.0;
    }

    private List<GeoPoint> closed(List<GeoPoint> points) {
        List<GeoPoint> closed = new ArrayList<>(points);
        if (!closed.isEmpty() && closed.get(0).distanceToAsDouble(closed.get(closed.size() - 1)) >= 1.0) {
            closed.add(closed.get(0));
        }
        return closed;
    }

    private double progressForPoint(List<GeoPoint> route, GeoPoint point) {
        return progressForPoint(route, cumulativeDistances(route), point);
    }

    private double[] progressSpan(List<GeoPoint> route, List<GeoPoint> points) {
        double[] cumulative = cumulativeDistances(route);
        double start = Double.MAX_VALUE;
        double end = 0;
        for (GeoPoint point : points) {
            double progress = progressForPoint(route, cumulative, point);
            start = Math.min(start, progress);
            end = Math.max(end, progress);
        }
        if (start == Double.MAX_VALUE) {
            start = 0;
        }
        return new double[]{start, end};
    }

    private double progressForPoint(List<GeoPoint> route, double[] cumulative, GeoPoint point) {
        double bestDistance = Double.MAX_VALUE;
        double bestProgress = 0;
        for (int i = 1; i < route.size(); i++) {
            GeoPoint projected = GeoPathUtils.projectPointToSegment(point, route.get(i - 1), route.get(i));
            double distance = point.distanceToAsDouble(projected);
            if (distance < bestDistance) {
                double segmentDistance = route.get(i - 1).distanceToAsDouble(route.get(i));
                double fraction = segmentDistance == 0 ? 0 : route.get(i - 1).distanceToAsDouble(projected) / segmentDistance;
                bestDistance = distance;
                bestProgress = cumulative[i - 1] + (segmentDistance * Math.max(0, Math.min(1, fraction)));
            }
        }
        return bestProgress;
    }

    private GeoPoint pointAtProgress(List<GeoPoint> route, double[] cumulative, double progress) {
        for (int i = 1; i < route.size(); i++) {
            double segmentStart = cumulative[i - 1];
            double segmentEnd = cumulative[i];
            if (progress <= segmentEnd) {
                double fraction = segmentEnd == segmentStart ? 0 : (progress - segmentStart) / (segmentEnd - segmentStart);
                return new GeoPoint(route.get(i - 1).getLatitude() + (route.get(i).getLatitude() - route.get(i - 1).getLatitude()) * fraction,
                        route.get(i - 1).getLongitude() + (route.get(i).getLongitude() - route.get(i - 1).getLongitude()) * fraction);
            }
        }
        return route.get(route.size() - 1);
    }

    private double[] cumulativeDistances(List<GeoPoint> route) {
        double[] cumulative = new double[route.size()];
        for (int i = 1; i < route.size(); i++) {
            cumulative[i] = cumulative[i - 1] + route.get(i - 1).distanceToAsDouble(route.get(i));
        }
        return cumulative;
    }

    private String cleanName(String name) {
        if (name == null) {
            return null;
        }
        String trimmed = name.trim();
        if (trimmed.isEmpty() || trimmed.matches("(?i)^(way|node|relation)?\\s*\\d+$")) {
            return null;
        }
        return trimmed;
    }

    private String capitalize(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        return text.substring(0, 1).toUpperCase(Locale.US) + text.substring(1);
    }

    private static final class ParsedOsm {
        final Map<Long, GeoPoint> nodes = new HashMap<>();
        final List<OsmFeature> features = new ArrayList<>();
    }

    private static final class OsmFeature {
        String type;
        long id;
        Map<String, String> tags = new HashMap<>();
        List<GeoPoint> points = new ArrayList<>();
    }

    private static final class ClosestMatch {
        double distanceMeters = Double.MAX_VALUE;
        double progressMeters;
    }

    private static final class OverpassResponse {
        List<OverpassElement> elements;
    }

    private static final class OverpassElement {
        String type;
        long id;
        Double lat;
        Double lon;
        List<Long> nodes;
        Map<String, String> tags;
    }
}
