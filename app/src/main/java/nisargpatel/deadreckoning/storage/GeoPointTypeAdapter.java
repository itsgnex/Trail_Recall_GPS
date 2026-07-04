package nisargpatel.deadreckoning.storage;

import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

import org.osmdroid.util.GeoPoint;

import java.io.IOException;

/**
 * Reliable JSON encoding for osmdroid GeoPoint (Gson cannot safely round-trip private fields alone).
 */
public class GeoPointTypeAdapter extends TypeAdapter<GeoPoint> {

    @Override
    public void write(JsonWriter out, GeoPoint value) throws IOException {
        if (value == null) {
            out.nullValue();
            return;
        }
        out.beginObject();
        out.name("lat").value(value.getLatitude());
        out.name("lon").value(value.getLongitude());
        out.name("alt").value(value.getAltitude());
        out.endObject();
    }

    @Override
    public GeoPoint read(JsonReader in) throws IOException {
        if (in.peek() == JsonToken.NULL) {
            in.nextNull();
            return null;
        }

        double lat = Double.NaN;
        double lon = Double.NaN;
        double alt = 0;

        in.beginObject();
        while (in.hasNext()) {
            String name = in.nextName();
            switch (name) {
                case "lat":
                case "mLatitude":
                    lat = in.nextDouble();
                    break;
                case "lon":
                case "mLongitude":
                    lon = in.nextDouble();
                    break;
                case "alt":
                case "mAltitude":
                    alt = in.nextDouble();
                    break;
                default:
                    in.skipValue();
                    break;
            }
        }
        in.endObject();

        if (Double.isNaN(lat) || Double.isNaN(lon)) {
            return null;
        }
        return new GeoPoint(lat, lon, alt);
    }
}
