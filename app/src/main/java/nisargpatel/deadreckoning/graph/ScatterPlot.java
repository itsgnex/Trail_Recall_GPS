package nisargpatel.deadreckoning.graph;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

import java.util.ArrayList;

public class ScatterPlot {

    private final String seriesName;
    private final ArrayList<Double> xList;
    private final ArrayList<Double> yList;
    private ScatterPlotView graphView;

    public ScatterPlot(String seriesName) {
        this.seriesName = seriesName;
        xList = new ArrayList<>();
        yList = new ArrayList<>();
    }

    public View getGraphView(Context context) {
        if (graphView == null) {
            graphView = new ScatterPlotView(context);
        }
        return graphView;
    }

    public void addPoint(double x, double y) {
        xList.add(x);
        yList.add(y);
        if (graphView != null) {
            graphView.invalidate();
        }
    }

    public float getLastXPoint() {
        double x = xList.get(xList.size() - 1);
        return (float) x;
    }

    public float getLastYPoint() {
        double y = yList.get(yList.size() - 1);
        return (float) y;
    }

    public void clearSet() {
        xList.clear();
        yList.clear();
        if (graphView != null) {
            graphView.invalidate();
        }
    }

    private double getMaxBound() {
        double max = 0;
        for (double num : xList) {
            max = Math.max(max, Math.abs(num));
        }
        for (double num : yList) {
            max = Math.max(max, Math.abs(num));
        }
        return Math.max(100, (Math.ceil(max / 100.0) * 100.0));
    }

    private class ScatterPlotView extends View {
        private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public ScatterPlotView(Context context) {
            super(context);
            axisPaint.setColor(Color.DKGRAY);
            axisPaint.setStrokeWidth(4f);

            pointPaint.setColor(Color.parseColor("#ff0099ff"));
            pointPaint.setStyle(Paint.Style.FILL);

            textPaint.setColor(Color.BLACK);
            textPaint.setTextSize(36f);

            gridPaint.setColor(Color.LTGRAY);
            gridPaint.setStrokeWidth(2f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);

            int w = getWidth();
            int h = getHeight();
            int pad = 80;
            float left = pad;
            float top = pad;
            float right = w - pad;
            float bottom = h - pad;
            float cx = (left + right) / 2f;
            float cy = (top + bottom) / 2f;

            canvas.drawColor(Color.WHITE);

            // axes
            canvas.drawLine(left, cy, right, cy, axisPaint);
            canvas.drawLine(cx, top, cx, bottom, axisPaint);

            // grid labels
            double bound = getMaxBound();
            canvas.drawText(seriesName, pad, 45, textPaint);
            canvas.drawText(String.format("%.0f", bound), right - 40, cy - 10, textPaint);
            canvas.drawText(String.format("%.0f", -bound), left, cy - 10, textPaint);
            canvas.drawText(String.format("%.0f", bound), cx + 10, top + 40, textPaint);
            canvas.drawText(String.format("%.0f", -bound), cx + 10, bottom, textPaint);

            // small grid lines
            for (int i = 1; i < 4; i++) {
                float dx = (right - left) * i / 4f;
                canvas.drawLine(left + dx, top, left + dx, bottom, gridPaint);
                float dy = (bottom - top) * i / 4f;
                canvas.drawLine(left, top + dy, right, top + dy, gridPaint);
            }

            // points
            if (xList.isEmpty()) return;

            for (int i = 0; i < xList.size(); i++) {
                double x = xList.get(i);
                double y = yList.get(i);
                float px = (float) (cx + (x / bound) * (right - cx));
                float py = (float) (cy - (y / bound) * (cy - top));
                canvas.drawCircle(px, py, 8f, pointPaint);
            }
        }
    }
}
