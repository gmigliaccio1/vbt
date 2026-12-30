package com.example.vbt.algorithm.detection.continuous;

import com.example.vbt.algorithm.config.LiftParameters;
import com.example.vbt.algorithm.config.LiftProfiles;
import com.example.vbt.algorithm.model.Lift;
import com.example.vbt.algorithm.model.Rep;
import com.example.vbt.algorithm.signal.GravityTracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Velocity curve of a recorded set, rebuilt from the raw samples, used by the review screen to
 * draw the graph and to measure a rep the live detector missed.
 */
public final class ReviewCurve {
    private static final double ACTIVE_VELOCITY = 0.10;
    private static final double ACTIVE_MARGIN_S = 1.5;

    public final double[] t;
    public final double[] v;
    public final double[] smooth;
    private final double[] gyro;
    private final double[] net;
    private final Lift lift;
    private final LiftParameters params;
    private final boolean closeGrip;
    private final double[][] source;
    private final int sourceFrom;
    private final int sourceTo;

    private ReviewCurve(double[] t, double[] v, double[] smooth, double[] gyro, double[] net, Lift lift,
                        LiftParameters params, boolean closeGrip, double[][] source, int from,
                        int to){
        this.t = t;
        this.v = v;
        this.smooth = smooth;
        this.gyro = gyro;
        this.net = net;
        this.lift = lift;
        this.params = params;
        this.closeGrip = closeGrip;
        this.source = source;
        this.sourceFrom = from;
        this.sourceTo = to;
    }

    public static ReviewCurve build(Lift lift, boolean closeGrip, double[] ts, double[] ax,
                                    double[] ay, double[] az, double[] gx, double[] gy,
                                    double[] gz, int from, int to){
        int n = to - from;
        if(n < 40 || ts[to - 1] - ts[from] < 1.0){
            return null;
        }
        LiftParameters p = LiftProfiles.continuousForLift(lift);
        if(lift == Lift.BENCH && closeGrip){
            p = LiftProfiles.BENCH_CLOSE_GRIP;
        }
        int calEnd = from;
        while(calEnd < to && ts[calEnd] - ts[from] < p.calibrationWindowS){
            calEnd++;
        }
        int m = calEnd - from;
        double[] bias = new double[3];
        double[] mag = new double[m];
        double[] c0 = new double[m];
        double[] c1 = new double[m];
        double[] c2 = new double[m];
        for(int i = 0; i < m; i++){
            int k = from + i;
            c0[i] = gx[k];
            c1[i] = gy[k];
            c2[i] = gz[k];
            mag[i] = Math.sqrt(ax[k] * ax[k] + ay[k] * ay[k] + az[k] * az[k]);
        }
        bias[0] = median(c0);
        bias[1] = median(c1);
        bias[2] = median(c2);
        double accMedian = median(mag);
        double accScale = 1.0;
        if(accMedian >= 0.8 && accMedian <= 1.2){
            accScale = 1.0 / accMedian;
        }
        double[] tt = new double[n];
        double[] net = new double[n];
        double[] gm = new double[n];
        GravityTracker tracker = new GravityTracker(p.orientationAlpha);
        double prevT = ts[from];
        for(int i = 0; i < n; i++){
            int k = from + i;
            double[] acc = {ax[k] * accScale, ay[k] * accScale, az[k] * accScale};
            double[] g = {gx[k] - bias[0], gy[k] - bias[1], gz[k] - bias[2]};
            double dt = Math.min(Math.max(ts[k] - prevT, 0.0), ContinuousRepAnalyzer.MAX_DT);
            prevT = ts[k];
            tt[i] = ts[k];
            net[i] = tracker.update(acc, g, dt);
            gm[i] = GravityTracker.norm(g);
        }
        double[] raw = new double[n];
        for(int i = 1; i < n; i++){
            double dt = Math.min(Math.max(tt[i] - tt[i - 1], 0.0), ContinuousRepAnalyzer.MAX_DT);
            raw[i] = raw[i - 1] + net[i] * dt;
        }
        List<double[]> knots = new ArrayList<>();
        double[] base = ContinuousRepAnalyzer.driftBaseLine(tt, net, gm, raw, n, knots, p);
        double[] v = new double[n];
        for(int i = 0; i < n; i++){
            v[i] = (raw[i] - base[i]) * p.velocityGain;
        }
        double fs = (n - 1) / (tt[n - 1] - tt[0]);
        double[] sm = ContinuousRepAnalyzer.smooth(v, Math.max(3,
                (int) Math.round(ContinuousRepAnalyzer.SMOOTH_S * fs)));
        return new ReviewCurve(tt, v, sm, gm, net, lift, p, closeGrip,
                new double[][]{ts, ax, ay, az, gx, gy, gz}, from, to);
    }

    /** First and last moment of clear movement (with a margin), or the whole curve. */
    public double[] activeRange(){
        int first = -1;
        int last = -1;
        for(int i = 0; i < smooth.length; i++){
            if(Math.abs(smooth[i]) > ACTIVE_VELOCITY){
                if(first < 0){
                    first = i;
                }
                last = i;
            }
        }
        if(first < 0){
            return new double[]{t[0], t[t.length - 1]};
        }
        return new double[]{Math.max(t[0], t[first] - ACTIVE_MARGIN_S),
                Math.min(t[t.length - 1], t[last] + ACTIVE_MARGIN_S)};
    }

    /**
     * Mean velocity, peak and ROM of a stretch of the recording. Like the live detector, the drift
     * is estimated only from the 60 s before the rep and a moment after it, so the shock of
     * re-racking the bar does not bend the baseline.
     */
    public Rep measure(double startS, double endS){
        double[] ts = source[0];
        int to = sourceTo;
        double limit = endS + Math.max(0.3, params.repSettleS);
        while(to > sourceFrom + 40 && ts[to - 1] > limit){
            to--;
        }
        int from = sourceFrom;
        while(from < to - 40 && ts[from] < endS - 60.0){
            from++;
        }
        ReviewCurve c = build(lift, closeGrip, ts, source[1], source[2], source[3], source[4],
                source[5], source[6], from, to);
        if(c == null){
            return null;
        }
        return c.measureHere(startS, endS);
    }

    private Rep measureHere(double startS, double endS){
        Rep r = ContinuousRepAnalyzer.measureForced(t, net, gyro, t.length, params, startS, endS);
        if(r == null){
            return null;
        }
        if(params.velocityGain != 1.0){
            r = new Rep(0, r.startS, r.endS, r.meanVelocity * params.velocityGain,
                    r.peakVelocity * params.velocityGain, r.meanGyro, r.romM * params.velocityGain);
        }
        if(lift == Lift.BENCH){
            List<Rep> one = new ArrayList<>();
            one.add(r);
            r = BenchAnalyzer.correctShortRom(one, params).get(0);
        }
        return r;
    }

    private static double median(double[] x){
        if(x.length == 0){
            return 0.0;
        }
        double[] c = x.clone();
        Arrays.sort(c);
        int n = c.length;
        if(n % 2 == 1){
            return c[n / 2];
        }
        return 0.5 * (c[n / 2 - 1] + c[n / 2]);
    }
}
