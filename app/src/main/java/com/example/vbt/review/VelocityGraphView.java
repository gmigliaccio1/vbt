package com.example.vbt.review;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Velocity-over-time graph with the reps shaded on it. One finger pans, two fingers zoom, a tap
 * on a shaded rep selects it. In "add" mode a drag selects a stretch of the curve instead.
 */
public class VelocityGraphView extends View {

    public interface Listener {
        void onRepTapped(ReviewEdits.ReviewedRep rep);

        void onRangeSelected(double startS, double endS);
    }

    private static final int COLOR_LINE = 0xFF006A60;
    private static final int COLOR_REP = 0x33006A60;
    private static final int COLOR_DELETED = 0x33B3261E;
    private static final int COLOR_ADDED = 0x55F59E0B;
    private static final int COLOR_SELECTION = 0x442563EB;
    private static final double MIN_SPAN_S = 0.8;

    private double[] t = new double[0];
    private double[] v = new double[0];
    private List<ReviewEdits.ReviewedRep> reps = new ArrayList<>();
    private double viewStart = 0.0;
    private double viewEnd = 10.0;
    private double dataStart = 0.0;
    private double dataEnd = 10.0;
    private boolean addMode = false;
    private double selA = Double.NaN;
    private double selB = Double.NaN;
    private Listener listener;

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint();
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final GestureDetector gestures;
    private final ScaleGestureDetector scaler;

    public VelocityGraphView(Context context){
        this(context, null);
    }

    public VelocityGraphView(Context context, AttributeSet attrs){
        super(context, attrs);
        float d = getResources().getDisplayMetrics().density;
        TypedValue tv = new TypedValue();
        int textColor = 0xFF888888;
        if(context.getTheme().resolveAttribute(android.R.attr.textColorPrimary, tv, true)){
            if(tv.resourceId != 0){
                textColor = context.getResources().getColor(tv.resourceId, context.getTheme());
            }else{
                textColor = tv.data;
            }
        }
        linePaint.setColor(COLOR_LINE);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(2f * d);
        axisPaint.setColor((textColor & 0x00FFFFFF) | 0x66000000);
        axisPaint.setStrokeWidth(1f * d);
        textPaint.setColor(textColor);
        textPaint.setTextSize(11f * d);
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener(){
            @Override
            public boolean onDown(MotionEvent e){
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy){
                if(addMode){
                    return true;
                }
                double span = viewEnd - viewStart;
                double shift = dx / Math.max(1, getWidth()) * span;
                moveView(shift);
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e){
                if(!addMode && listener != null){
                    double time = xToTime(e.getX());
                    for(ReviewEdits.ReviewedRep r : reps){
                        if(time >= r.rep.startS && time <= r.rep.endS){
                            listener.onRepTapped(r);
                            return true;
                        }
                    }
                }
                return true;
            }
        });
        scaler = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            @Override
            public boolean onScale(ScaleGestureDetector detector){
                float f = detector.getScaleFactor();
                if(f > 0f){
                    zoomAround(xToTime(detector.getFocusX()), 1.0 / f);
                }
                return true;
            }
        });
    }

    public void setListener(Listener l){
        listener = l;
    }

    public void setData(double[] times, double[] velocity, double from, double to){
        t = times;
        v = velocity;
        dataStart = from;
        dataEnd = Math.max(to, from + MIN_SPAN_S);
        viewStart = dataStart;
        viewEnd = dataEnd;
        selA = Double.NaN;
        selB = Double.NaN;
        invalidate();
    }

    public void setReps(List<ReviewEdits.ReviewedRep> list){
        reps = list;
        invalidate();
    }

    public void setAddMode(boolean on){
        addMode = on;
        selA = Double.NaN;
        selB = Double.NaN;
        invalidate();
    }

    public void clearSelection(){
        selA = Double.NaN;
        selB = Double.NaN;
        invalidate();
    }

    public void fit(){
        viewStart = dataStart;
        viewEnd = dataEnd;
        invalidate();
    }

    public void zoom(double factor){
        zoomAround(0.5 * (viewStart + viewEnd), factor);
    }

    public void showRange(double from, double to){
        double pad = Math.max(1.0, 0.5 * (to - from));
        viewStart = Math.max(dataStart, from - pad);
        viewEnd = Math.min(dataEnd, to + pad);
        invalidate();
    }

    private void zoomAround(double center, double factor){
        double span = (viewEnd - viewStart) * factor;
        span = Math.max(MIN_SPAN_S, Math.min(span, dataEnd - dataStart));
        double ratio = (center - viewStart) / Math.max(1e-9, viewEnd - viewStart);
        viewStart = center - ratio * span;
        viewEnd = viewStart + span;
        clampView();
        invalidate();
    }

    private void moveView(double shift){
        viewStart += shift;
        viewEnd += shift;
        clampView();
        invalidate();
    }

    private void clampView(){
        double span = viewEnd - viewStart;
        if(viewStart < dataStart){
            viewStart = dataStart;
            viewEnd = viewStart + span;
        }
        if(viewEnd > dataEnd){
            viewEnd = dataEnd;
            viewStart = Math.max(dataStart, viewEnd - span);
        }
    }

    private double xToTime(float x){
        return viewStart + x / Math.max(1, getWidth()) * (viewEnd - viewStart);
    }

    private float timeToX(double time){
        return (float) ((time - viewStart) / (viewEnd - viewStart) * getWidth());
    }

    @Override
    public boolean onTouchEvent(MotionEvent e){
        if(addMode){
            float x = e.getX();
            int action = e.getActionMasked();
            if(action == MotionEvent.ACTION_DOWN){
                getParent().requestDisallowInterceptTouchEvent(true);
                selA = xToTime(x);
                selB = selA;
            }else if(action == MotionEvent.ACTION_MOVE){
                selB = xToTime(x);
            }else if(action == MotionEvent.ACTION_UP){
                selB = xToTime(x);
                double a = Math.min(selA, selB);
                double b = Math.max(selA, selB);
                if(b - a > 0.15 && listener != null){
                    listener.onRangeSelected(a, b);
                }else{
                    clearSelection();
                }
            }
            invalidate();
            return true;
        }
        scaler.onTouchEvent(e);
        if(!scaler.isInProgress()){
            gestures.onTouchEvent(e);
        }
        if(e.getActionMasked() == MotionEvent.ACTION_DOWN){
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c){
        int w = getWidth();
        int h = getHeight();
        if(w == 0 || h == 0 || t.length < 2){
            return;
        }
        float top = 18f * getResources().getDisplayMetrics().density;
        float bottom = h - 4f;
        // vertical range from the visible part of the curve
        int first = lowerBound(viewStart);
        int last = Math.min(t.length - 1, lowerBound(viewEnd));
        double vMax = 0.5;
        double vMin = -0.1;
        for(int i = first; i <= last; i++){
            vMax = Math.max(vMax, v[i]);
            vMin = Math.min(vMin, v[i]);
        }
        vMax *= 1.1;
        final double vMaxF = vMax;
        final double vMinF = vMin;
        final float topF = top;
        final float bottomF = bottom;
        // reps
        for(ReviewEdits.ReviewedRep r : reps){
            if(r.rep.endS < viewStart || r.rep.startS > viewEnd){
                continue;
            }
            if(r.deleted){
                fillPaint.setColor(COLOR_DELETED);
            }else if(r.added){
                fillPaint.setColor(COLOR_ADDED);
            }else{
                fillPaint.setColor(COLOR_REP);
            }
            float x0 = timeToX(r.rep.startS);
            float x1 = timeToX(r.rep.endS);
            c.drawRect(x0, topF, x1, bottomF, fillPaint);
            String label = r.deleted ? "x" : String.valueOf(r.number);
            c.drawText(label, x0 + 3f, topF - 4f, textPaint);
        }
        if(!Double.isNaN(selA)){
            fillPaint.setColor(COLOR_SELECTION);
            c.drawRect(timeToX(Math.min(selA, selB)), topF, timeToX(Math.max(selA, selB)),
                    bottomF, fillPaint);
        }
        // zero line
        float zeroY = valueToY(0.0, vMinF, vMaxF, topF, bottomF);
        c.drawLine(0, zeroY, w, zeroY, axisPaint);
        // curve, about one point every two pixels
        int step = Math.max(1, (last - first) / Math.max(1, w / 2));
        path.reset();
        boolean started = false;
        for(int i = first; i <= last; i += step){
            float x = timeToX(t[i]);
            float y = valueToY(v[i], vMinF, vMaxF, topF, bottomF);
            if(!started){
                path.moveTo(x, y);
                started = true;
            }else{
                path.lineTo(x, y);
            }
        }
        c.drawPath(path, linePaint);
        // time labels
        double span = viewEnd - viewStart;
        double tick = span > 60 ? 10 : span > 20 ? 5 : span > 8 ? 2 : 1;
        for(double tt = Math.ceil(viewStart / tick) * tick; tt < viewEnd; tt += tick){
            float x = timeToX(tt);
            c.drawLine(x, bottomF - 6f, x, bottomF, axisPaint);
            c.drawText(String.format(java.util.Locale.US, "%.0fs", tt), x + 2f, bottomF - 8f,
                    textPaint);
        }
        c.drawText(String.format(java.util.Locale.US, "%.1f m/s", vMaxF), 4f, topF + 12f, textPaint);
    }

    private static float valueToY(double value, double vMin, double vMax, float top, float bottom){
        return (float) (bottom - (value - vMin) / (vMax - vMin) * (bottom - top));
    }

    private int lowerBound(double time){
        int lo = 0;
        int hi = t.length - 1;
        while(lo < hi){
            int mid = (lo + hi) >>> 1;
            if(t[mid] < time){
                lo = mid + 1;
            }else{
                hi = mid;
            }
        }
        return lo;
    }
}
