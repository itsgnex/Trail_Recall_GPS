package nisargpatel.deadreckoning.activity;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import nisargpatel.deadreckoning.R;
import nisargpatel.deadreckoning.trail.TrailCommandCoordinator;
import nisargpatel.deadreckoning.trail.TrailSpeakBus;

public class MainContainerActivity extends AppCompatActivity {

    private BottomNavigationView bottomNavigation;

    private MapFragment mapFragment;
    private StepsFragment stepsFragment;
    private Fragment currentFragment;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main_container);

        initViews();
        initFragments();
        setupBottomNavigation();
        setupMentraQuickAccess();
        TrailCommandCoordinator.ensureRunning(this);
        TrailSpeakBus.init(this);
    }

    private void initViews() {
        bottomNavigation = findViewById(R.id.bottomNavigation);
    }

    private void initFragments() {
        mapFragment = new MapFragment();
        stepsFragment = new StepsFragment();

        getSupportFragmentManager().beginTransaction()
                .add(R.id.fragmentContainer, stepsFragment, "steps")
                .hide(stepsFragment)
                .add(R.id.fragmentContainer, mapFragment, "map")
                .commit();

        currentFragment = mapFragment;
    }

    private void setupBottomNavigation() {
        bottomNavigation.setOnItemSelectedListener(item -> {
            int itemId = item.getItemId();

            if (itemId == R.id.nav_map) {
                showFragment(mapFragment);
                return true;
            } else if (itemId == R.id.nav_steps) {
                showFragment(stepsFragment);
                return true;
            } else if (itemId == R.id.nav_history) {
                startActivity(new Intent(this, HistoryActivity.class));
                return false;
            } else if (itemId == R.id.nav_calibrate) {
                startActivity(new Intent(this, CalibrationActivity.class));
                return false;
            } else if (itemId == R.id.nav_guide) {
                startActivity(new Intent(this, GuideActivity.class));
                return false;
            }

            return false;
        });
    }

    private void setupMentraQuickAccess() {
        View button = findViewById(R.id.openMentraLiveButton);
        button.setOnClickListener(v -> startActivity(new Intent(this, MentraLiveActivity.class)));
    }

    private void showFragment(Fragment fragment) {
        if (fragment == currentFragment) return;

        getSupportFragmentManager().beginTransaction()
                .hide(currentFragment)
                .show(fragment)
                .setTransition(FragmentTransaction.TRANSIT_FRAGMENT_FADE)
                .commit();

        currentFragment = fragment;
    }

    @Override
    protected void onResume() {
        super.onResume();
        bottomNavigation.setSelectedItemId(R.id.nav_map);
    }
}
