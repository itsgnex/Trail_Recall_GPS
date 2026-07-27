package nisargpatel.deadreckoning.activity;

import android.app.ListActivity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.Toast;

import nisargpatel.deadreckoning.R;
import nisargpatel.deadreckoning.trail.GlassesAudioPlayer;

public class DebugToolsActivity extends ListActivity {

    private static final String[] DEBUG_TOOLS_LIST = {
            "Step Counter",
            "Heading Test",
            "Data Collector",
            "Mentra Live Glasses",
            "Developer Route Builder",
            "Saved Routes",
            "Sim: Straight Route",
            "Sim: Y Junction Left",
            "Sim: Y Junction Right",
            "Sim: Wrong Turn",
            "Sim: Loop Route",
            "Sim: Same Junction Twice",
            "Clear common audio cache"
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_debug_tools);
        setListAdapter(new ArrayAdapter<>(DebugToolsActivity.this, android.R.layout.simple_list_item_1, DEBUG_TOOLS_LIST));
    }

    @Override
    protected void onListItemClick(ListView l, View v, int position, long id) {
        super.onListItemClick(l, v, position, id);

        switch (position) {
            case 0:
                startActivity(new Intent(DebugToolsActivity.this, StepCountActivity.class));
                break;
            case 1:
                startActivity(new Intent(DebugToolsActivity.this, HeadingActivity.class));
                break;
            case 2:
                startActivity(new Intent(DebugToolsActivity.this, DataCollectActivity.class));
                break;
            case 3:
                startActivity(new Intent(DebugToolsActivity.this, MentraLiveActivity.class));
                break;
            case 4:
                startActivity(new Intent(DebugToolsActivity.this, DeveloperRouteBuilderActivity.class));
                break;
            case 5:
                startActivity(new Intent(DebugToolsActivity.this, DeveloperRouteLibraryActivity.class));
                break;
            case 6:
                openSimulation("straight_route.json");
                break;
            case 7:
                openSimulation("y_junction_left.json");
                break;
            case 8:
                openSimulation("y_junction_right.json");
                break;
            case 9:
                openSimulation("wrong_turn.json");
                break;
            case 10:
                openSimulation("loop_route.json");
                break;
            case 11:
                openSimulation("route_passing_same_junction_twice.json");
                break;
            case 12:
                int removed = GlassesAudioPlayer.clearCommonAudioCache(this);
                Toast.makeText(this, "Cleared " + removed + " common audio files", Toast.LENGTH_SHORT).show();
                break;
            default:
                break;
        }
    }

    private void openSimulation(String assetName) {
        Intent intent = new Intent(DebugToolsActivity.this, MainNavigationActivity.class);
        intent.putExtra("simulation_mode", true);
        intent.putExtra("simulation_route_name", assetName);
        startActivity(intent);
    }
}
