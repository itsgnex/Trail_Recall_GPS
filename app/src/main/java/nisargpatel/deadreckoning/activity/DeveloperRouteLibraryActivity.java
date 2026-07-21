package nisargpatel.deadreckoning.activity;

import android.app.ListActivity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import nisargpatel.deadreckoning.model.DeveloperRoute;
import nisargpatel.deadreckoning.storage.DeveloperRouteStorage;

public class DeveloperRouteLibraryActivity extends ListActivity {

    private final List<DeveloperRoute> routes = new ArrayList<>();
    private DeveloperRouteStorage routeStorage;
    private ArrayAdapter<String> adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        routeStorage = new DeveloperRouteStorage(this);
        setTitle("Saved Routes");
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        setListAdapter(adapter);
        refreshRoutes();
    }

    @Override
    protected void onListItemClick(ListView l, View v, int position, long id) {
        super.onListItemClick(l, v, position, id);
        if (position < 0 || position >= routes.size()) {
            return;
        }
        showRouteActions(routes.get(position));
    }

    private void refreshRoutes() {
        routes.clear();
        routes.addAll(routeStorage.getAllRoutes());
        routes.sort((a, b) -> Long.compare(b.getUpdatedAt(), a.getUpdatedAt()));

        List<String> labels = new ArrayList<>();
        for (DeveloperRoute route : routes) {
            labels.add(formatRouteSummary(route));
        }
        adapter.clear();
        adapter.addAll(labels);
        adapter.notifyDataSetChanged();
    }

    private String formatRouteSummary(DeveloperRoute route) {
        if (route == null) {
            return "Unknown route";
        }
        String name = route.getName() != null && !route.getName().isEmpty() ? route.getName() : "Unnamed route";
        String source = route.getSource() != null ? route.getSource().name() : "DRAWN";
        int points = route.getSimulationPoints() != null && !route.getSimulationPoints().isEmpty()
                ? route.getSimulationPoints().size()
                : route.getOriginalPoints() != null ? route.getOriginalPoints().size() : 0;
        int junctions = route.getDecisionPoints() != null ? route.getDecisionPoints().size() : 0;
        String status = route.getOsmCacheStatus() != null ? route.getOsmCacheStatus() : "Not processed";
        double distanceMeters = DeveloperRouteStorage.routeDistanceMeters(
                route.getSimulationPoints() != null && !route.getSimulationPoints().isEmpty()
                        ? route.getSimulationPoints()
                        : route.getOriginalPoints());
        return String.format(Locale.US, "%s\nSTART %s\nDESTINATION %s\n%s · %d pts · %.0fm · %d junctions\n%s",
                name,
                formatPoint(route.getStartPoint()),
                formatPoint(route.getDestinationPoint()),
                source,
                points,
                distanceMeters,
                junctions,
                status);
    }

    private String formatPoint(org.osmdroid.util.GeoPoint point) {
        if (point == null) {
            return "missing";
        }
        return String.format(Locale.US, "%.5f, %.5f", point.getLatitude(), point.getLongitude());
    }

    private void showRouteActions(DeveloperRoute route) {
        String[] items = {"Open", "Simulate", "Rename", "Duplicate", "Delete", "Rebuild OSM"};
        new AlertDialog.Builder(this)
                .setTitle(route.getName() != null ? route.getName() : "Saved Route")
                .setItems(items, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            openRoute(route);
                            break;
                        case 1:
                            simulateRoute(route);
                            break;
                        case 2:
                            renameRoute(route);
                            break;
                        case 3:
                            duplicateRoute(route);
                            break;
                        case 4:
                            confirmDelete(route);
                            break;
                        case 5:
                            rebuildOsm(route);
                            break;
                        default:
                            break;
                    }
                })
                .show();
    }

    private void openRoute(DeveloperRoute route) {
        Intent intent = new Intent(this, DeveloperRouteBuilderActivity.class);
        intent.putExtra("route_id", route.getId());
        startActivity(intent);
    }

    private void simulateRoute(DeveloperRoute route) {
        if (route == null || route.getSimulationPoints() == null || route.getSimulationPoints().size() < 2
                || !route.hasValidEndpoints()) {
            Toast.makeText(this, "Route needs a valid START and DESTINATION", Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = new Intent(this, MainNavigationActivity.class);
        intent.putExtra("simulation_mode", true);
        intent.putExtra("simulation_route_id", route.getId());
        startActivity(intent);
    }

    private void renameRoute(DeveloperRoute route) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setText(route.getName() != null ? route.getName() : "");

        new AlertDialog.Builder(this)
                .setTitle("Rename route")
                .setView(input)
                .setPositiveButton("Save", (dialog, which) -> {
                    String name = input.getText() != null ? input.getText().toString().trim() : "";
                    if (name.isEmpty()) {
                        Toast.makeText(this, "Name can't be empty", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    routeStorage.renameRoute(route.getId(), name);
                    refreshRoutes();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void duplicateRoute(DeveloperRoute route) {
        DeveloperRoute copy = routeStorage.duplicateRoute(route.getId());
        if (copy == null) {
            Toast.makeText(this, "Could not duplicate route", Toast.LENGTH_SHORT).show();
            return;
        }
        refreshRoutes();
        Toast.makeText(this, "Route duplicated", Toast.LENGTH_SHORT).show();
    }

    private void confirmDelete(DeveloperRoute route) {
        new AlertDialog.Builder(this)
                .setTitle("Delete route?")
                .setMessage("This will remove the saved route from app storage.")
                .setPositiveButton("Delete", (dialog, which) -> {
                    routeStorage.deleteRoute(route.getId());
                    refreshRoutes();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void rebuildOsm(DeveloperRoute route) {
        if (route.getSimulationPoints() == null || route.getSimulationPoints().size() < 2) {
            Toast.makeText(this, "Route has no simulation points", Toast.LENGTH_SHORT).show();
            return;
        }
        new nisargpatel.deadreckoning.storage.OsmCacheManager(this)
                .refreshAsync(route.getId(), route.getSimulationPoints(), null, status -> runOnUiThread(() -> {
                    route.setOsmCacheStatus(status != null ? status : "Downloading OSM");
                }), snapshot -> runOnUiThread(() -> {
                    if (routeStorage.getRoute(route.getId()) == null) {
                        refreshRoutes();
                        Toast.makeText(this, "OSM finished, but route was deleted", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (snapshot != null) {
                        route.setOsmCacheStatus("Ready for simulation");
                        route.setOsmRawJson(snapshot.rawJson);
                        route.setDecisionPoints(snapshot.decisionPoints);
                        route.setOsmCacheBounds(snapshot.bounds);
                        route.setOsmFetchTimestamp(snapshot.fetchTimestamp);
                        route.setOsmCacheExpansionLevel(snapshot.expansionLevel);
                    } else {
                        route.setOsmCacheStatus("OSM unavailable, route still saved");
                    }
                    routeStorage.saveRoute(route);
                    refreshRoutes();
                }));
        Toast.makeText(this, "Refreshing OSM", Toast.LENGTH_SHORT).show();
    }
}
