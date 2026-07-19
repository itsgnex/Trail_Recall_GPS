package nisargpatel.deadreckoning.storage;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osmdroid.util.GeoPoint;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

import nisargpatel.deadreckoning.model.DeveloperRoute;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class DeveloperRouteStorageTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void saveLoadRenameDuplicateDeleteRoundTripByStableId() throws Exception {
        DeveloperRouteStorage storage = new DeveloperRouteStorage(new File(temporaryFolder.getRoot(), "routes.json"));
        DeveloperRoute route = new DeveloperRoute();
        String routeId = route.getId();
        route.setName("Loop");
        route.setOriginalPoints(Arrays.asList(new GeoPoint(0.0, 0.0), new GeoPoint(0.0, 0.001)));

        storage.saveRoute(route);
        storage.renameRoute(routeId, "Renamed Loop");
        DeveloperRoute copy = storage.duplicateRoute(routeId);

        assertEquals(routeId, storage.getRoute(routeId).getId());
        assertEquals("Renamed Loop", storage.getRoute(routeId).getName());
        assertEquals(0.0, storage.getRoute(routeId).getStartPoint().getLatitude(), 0.000001);
        assertEquals(0.001, storage.getRoute(routeId).getDestinationPoint().getLongitude(), 0.000001);
        assertNotEquals(routeId, copy.getId());
        assertEquals(2, storage.getAllRoutes().size());

        storage.deleteRoute(copy.getId());

        assertEquals(1, storage.getAllRoutes().size());
        assertEquals(routeId, storage.getAllRoutes().get(0).getId());
    }

    @Test
    public void corruptJsonReturnsEmptyListWithoutDeletingFile() throws Exception {
        File file = new File(temporaryFolder.getRoot(), "routes.json");
        Files.write(file.toPath(), "{not-json".getBytes(StandardCharsets.UTF_8));
        DeveloperRouteStorage storage = new DeveloperRouteStorage(file);

        assertTrue(storage.getAllRoutes().isEmpty());
        assertTrue(file.exists());
        assertFalse(new File(temporaryFolder.getRoot(), "routes.json.tmp").exists());
    }

    @Test
    public void oldSavedRouteDerivesStartAndDestinationFromPoints() {
        DeveloperRoute route = new DeveloperRoute();
        route.setOriginalPoints(Arrays.asList(
                new GeoPoint(1.0, 2.0),
                new GeoPoint(3.0, 4.0),
                new GeoPoint(5.0, 6.0)
        ));

        assertEquals(1.0, route.getStartPoint().getLatitude(), 0.000001);
        assertEquals(2.0, route.getStartPoint().getLongitude(), 0.000001);
        assertEquals(5.0, route.getDestinationPoint().getLatitude(), 0.000001);
        assertEquals(6.0, route.getDestinationPoint().getLongitude(), 0.000001);
    }

    @Test
    public void addingPointsUpdatesOnlyDestination() {
        DeveloperRoute route = new DeveloperRoute();
        route.setOriginalPoints(Arrays.asList(
                new GeoPoint(1.0, 2.0),
                new GeoPoint(3.0, 4.0)
        ));
        route.setOriginalPoints(Arrays.asList(
                new GeoPoint(1.0, 2.0),
                new GeoPoint(3.0, 4.0),
                new GeoPoint(5.0, 6.0)
        ));

        assertEquals(1.0, route.getStartPoint().getLatitude(), 0.000001);
        assertEquals(5.0, route.getDestinationPoint().getLatitude(), 0.000001);
    }
}
