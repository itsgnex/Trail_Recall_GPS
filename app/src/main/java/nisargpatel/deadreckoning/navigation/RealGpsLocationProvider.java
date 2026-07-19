package nisargpatel.deadreckoning.navigation;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

import java.util.function.Consumer;

public class RealGpsLocationProvider implements LocationProvider {

    private final Context context;
    private final FusedLocationProviderClient fusedLocationClient;
    private LocationCallback locationCallback;
    private Consumer<NavigationLocation> callback;

    public RealGpsLocationProvider(Context context) {
        this.context = context.getApplicationContext();
        this.fusedLocationClient = LocationServices.getFusedLocationProviderClient(this.context);
    }

    @Override
    public void start(Consumer<NavigationLocation> callback) {
        this.callback = callback;
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        stop();

        if (locationCallback == null) {
            locationCallback = new LocationCallback() {
                @Override
                public void onLocationResult(LocationResult locationResult) {
                    if (locationResult == null || RealGpsLocationProvider.this.callback == null) {
                        return;
                    }
                    Location location = locationResult.getLastLocation();
                    if (location != null) {
                        RealGpsLocationProvider.this.callback.accept(toNavigationLocation(location));
                    }
                }
            };
        }

        requestUpdates();
    }

    @SuppressLint("MissingPermission")
    private void requestUpdates() {
        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000)
                .setMinUpdateIntervalMillis(500)
                .build();
        fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper());
        fusedLocationClient.getLastLocation().addOnSuccessListener(location -> {
            if (location != null && callback != null) {
                callback.accept(toNavigationLocation(location));
            }
        });
    }

    private NavigationLocation toNavigationLocation(Location location) {
        Double heading = location.hasBearing() ? (double) location.getBearing() : null;
        return new NavigationLocation(
                location.getLatitude(),
                location.getLongitude(),
                location.hasAccuracy() ? location.getAccuracy() : Float.NaN,
                heading,
                location.hasSpeed() ? (double) location.getSpeed() : null,
                location.getTime(),
                false
        );
    }

    @Override
    public void stop() {
        if (locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback);
        }
    }
}
