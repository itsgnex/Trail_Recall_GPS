package nisargpatel.deadreckoning.navigation;

import org.junit.Test;
import org.osmdroid.util.GeoPoint;

import java.util.Arrays;
import java.util.List;

import nisargpatel.deadreckoning.model.RouteContextDescription;
import nisargpatel.deadreckoning.model.RouteContextFeature;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RouteContextExtractorTest {

    private final RouteContextExtractor extractor = new RouteContextExtractor();

    @Test
    public void routePassesThroughParkingPolygon() {
        RouteContextDescription context = extractor.extract(route(), json(
                node(1, -0.0001, 0.0010), node(2, -0.0001, 0.0020),
                node(3, 0.0001, 0.0020), node(4, 0.0001, 0.0010),
                way(10, "1,2,3,4,1", "\"amenity\":\"parking\"")),
                route(), point(0, 0), null);

        RouteContextFeature feature = context.getFeatures().get(0);
        assertEquals(RouteContextFeature.FeatureType.PARKING_AREA, feature.getFeatureType());
        assertEquals(RouteContextFeature.RelationToRoute.THROUGH, feature.getRelationToRoute());
        assertTrue(context.getSummaryText().contains("Pass through a parking area"));
    }

    @Test
    public void routeBesideParkingPolygonIsNotThrough() {
        RouteContextDescription context = extractor.extract(route(), json(
                node(1, 0.00008, 0.0010), node(2, 0.00008, 0.0020),
                node(3, 0.00018, 0.0020), node(4, 0.00018, 0.0010),
                way(10, "1,2,3,4,1", "\"amenity\":\"parking\"")),
                route(), point(0, 0), null);

        RouteContextFeature feature = context.getFeatures().get(0);
        assertEquals(RouteContextFeature.RelationToRoute.BESIDE, feature.getRelationToRoute());
        assertFalse(context.getSummaryText().contains("through"));
    }

    @Test
    public void routeFollowsPathAndFootway() {
        RouteContextDescription context = extractor.extract(route(), json(
                node(1, 0, 0), node(2, 0, 0.0010), node(3, 0, 0.0020), node(4, 0, 0.0030),
                way(10, "1,2", "\"highway\":\"path\""),
                way(11, "3,4", "\"highway\":\"footway\"")),
                route(), point(0, 0), null);

        assertTrue(context.getFeatures().stream().anyMatch(feature ->
                feature.getFeatureType() == RouteContextFeature.FeatureType.TRAIL
                        && feature.getRelationToRoute() == RouteContextFeature.RelationToRoute.ON_ROUTE));
        assertTrue(context.getFeatures().stream().anyMatch(feature ->
                feature.getFeatureType() == RouteContextFeature.FeatureType.FOOTPATH
                        && feature.getRelationToRoute() == RouteContextFeature.RelationToRoute.ON_ROUTE));
    }

    @Test
    public void routePassesBesideNamedSportsField() {
        RouteContextDescription context = extractor.extract(route(), json(
                node(1, 0.00008, 0.0010), node(2, 0.00008, 0.0020),
                node(3, 0.00018, 0.0020), node(4, 0.00018, 0.0010),
                way(10, "1,2,3,4,1", "\"leisure\":\"pitch\",\"name\":\"Rogers Field\"")),
                route(), point(0, 0), null);

        RouteContextFeature feature = context.getFeatures().get(0);
        assertEquals("Rogers Field", feature.getName());
        assertEquals(RouteContextFeature.FeatureType.SPORTS_FIELD, feature.getFeatureType());
        assertEquals(RouteContextFeature.RelationToRoute.BESIDE, feature.getRelationToRoute());
        assertTrue(context.getSummaryText().contains("Rogers Field"));
    }

    @Test
    public void unnamedFeatureUsesGenericWordingAndDoesNotInventName() {
        RouteContextDescription context = extractor.extract(route(), json(
                node(1, 0.00008, 0.0010), node(2, 0.00008, 0.0020),
                node(3, 0.00018, 0.0020), node(4, 0.00018, 0.0010),
                way(10, "1,2,3,4,1", "\"building\":\"yes\"")),
                route(), point(0, 0), null);

        RouteContextFeature feature = context.getFeatures().get(0);
        assertEquals(RouteContextFeature.FeatureType.BUILDING, feature.getFeatureType());
        assertEquals(null, feature.getName());
        assertTrue(context.getSummaryText().contains("a building"));
        assertFalse(context.getSummaryText().contains("10"));
    }

    @Test
    public void featuresAreOrderedByRouteProgressAndReconnectAppearsLast() {
        RouteContextDescription context = extractor.extract(route(), json(
                node(1, 0, 0.0025), node(2, 0, 0.0028), node(3, 0, 0.0004), node(4, 0, 0.0008),
                way(10, "1,2", "\"highway\":\"footway\""),
                way(11, "3,4", "\"highway\":\"path\"")),
                route(), point(0, 0), point(0, 0.003));

        List<RouteContextFeature> features = context.getFeatures();
        assertEquals(RouteContextFeature.FeatureType.TRAIL, features.get(0).getFeatureType());
        assertEquals(RouteContextFeature.FeatureType.FOOTPATH, features.get(1).getFeatureType());
        assertEquals(RouteContextFeature.RelationToRoute.RECONNECTS_TO_SAVED_ROUTE,
                features.get(features.size() - 1).getRelationToRoute());
    }

    @Test
    public void duplicateAndConsecutiveTrailSegmentsAreMerged() {
        RouteContextDescription context = extractor.extract(route(), json(
                node(1, 0, 0), node(2, 0, 0.001), node(3, 0, 0.0011), node(4, 0, 0.002),
                way(10, "1,2", "\"highway\":\"path\""),
                way(11, "3,4", "\"highway\":\"path\"")),
                route(), point(0, 0), null);

        long trailCount = context.getFeatures().stream()
                .filter(feature -> feature.getFeatureType() == RouteContextFeature.FeatureType.TRAIL)
                .count();
        assertEquals(1, trailCount);
    }

    @Test
    public void maximumUsefulFeatureCountIsEnforced() {
        RouteContextDescription context = extractor.extract(route(), json(
                node(1, 0, 0.0001), node(2, 0, 0.0002), node(3, 0, 0.0006), node(4, 0, 0.0007),
                node(5, 0, 0.0011), node(6, 0, 0.0012), node(7, 0, 0.0016), node(8, 0, 0.0017),
                node(9, 0, 0.0021), node(10, 0, 0.0022), node(11, 0, 0.0026), node(12, 0, 0.0027),
                way(20, "1,2", "\"highway\":\"footway\",\"name\":\"One\""),
                way(21, "3,4", "\"highway\":\"footway\",\"name\":\"Two\""),
                way(22, "5,6", "\"highway\":\"footway\",\"name\":\"Three\""),
                way(23, "7,8", "\"highway\":\"footway\",\"name\":\"Four\""),
                way(24, "9,10", "\"highway\":\"footway\",\"name\":\"Five\""),
                way(25, "11,12", "\"highway\":\"footway\",\"name\":\"Six\"")),
                route(), point(0, 0), null);

        assertTrue(context.getFeatures().size() <= RouteContextExtractor.MAX_USEFUL_FEATURES);
    }

    @Test
    public void missingSemanticDataProducesFallbackText() {
        RouteContextDescription context = extractor.extract(route(), "", route(), point(0, 0), null);

        assertEquals(RouteContextDescription.DataCoverageStatus.NO_SEMANTIC_DATA, context.getDataCoverageStatus());
        assertTrue(context.getSummaryText().contains("Detailed landmark information is unavailable"));
    }

    @Test
    public void twuLikeFixtureUsesGeometryForParkingRelationship() {
        RouteContextDescription context = extractor.extract(route(), json(
                node(1, 0, 0), node(2, 0, 0.0010), node(3, -0.0001, 0.0012),
                node(4, -0.0001, 0.0022), node(5, 0.0001, 0.0022), node(6, 0.0001, 0.0012),
                way(10, "1,2", "\"highway\":\"path\""),
                way(11, "3,4,5,6,3", "\"amenity\":\"parking\"")),
                route(), point(0, 0), point(0, 0.003));

        assertTrue(context.getSummaryText().contains("Follow the trail"));
        assertTrue(context.getSummaryText().contains("parking area"));
        assertTrue(context.getSummaryText().contains("reconnect with your saved route"));
    }

    private static List<GeoPoint> route() {
        return Arrays.asList(point(0, 0), point(0, 0.003));
    }

    private static GeoPoint point(double lat, double lon) {
        return new GeoPoint(lat, lon);
    }

    private static String json(String... elements) {
        return "{\"elements\":[" + String.join(",", elements) + "]}";
    }

    private static String node(long id, double lat, double lon) {
        return String.format(java.util.Locale.US,
                "{\"type\":\"node\",\"id\":%d,\"lat\":%.6f,\"lon\":%.6f}", id, lat, lon);
    }

    private static String way(long id, String nodes, String tags) {
        return "{\"type\":\"way\",\"id\":" + id + ",\"nodes\":[" + nodes + "],\"tags\":{" + tags + "}}";
    }
}
