package com.example.vbt.algorithm.config;

public final class LiftParameters {
    public final double calibrationWindowS;
    public final double orientationAlpha;
    public final double minPeakHeight;
    public final double minRepDistanceS;
    public final double minRepDurationS;
    // streaming only
    public final double calibStillGyroStd;
    public final double calibStillAccStd;
    public final double minRomM;
    public final double maxRomM;
    public final double repEndFraction;
    public final double maxRepGyroDps;
    public final double cycleOffsetMaxS;
    public final double repSettleS;
    public final double velocityGain;
    public final double knotSmoothS;
    public final double knotAccStd;
    public final double knotWindowS;
    public final double relaxKnotSmoothS;
    public final double relaxKnotAccStd;
    public final double relaxKnotTolM;
    public final double referenceRomM;
    public final double maxReportDelayS;
    public final boolean trimRackSpike;
    public final double peakGain;

    private LiftParameters(Builder b) {
        this.calibrationWindowS = b.calibrationWindowS;
        this.orientationAlpha = b.orientationAlpha;
        this.minPeakHeight = b.minPeakHeight;
        this.minRepDistanceS = b.minRepDistanceS;
        this.minRepDurationS = b.minRepDurationS;
        this.calibStillGyroStd = b.calibStillGyroStd;
        this.calibStillAccStd = b.calibStillAccStd;
        this.minRomM = b.minRomM;
        this.maxRomM = b.maxRomM;
        this.repEndFraction = b.repEndFraction;
        this.maxRepGyroDps = b.maxRepGyroDps;
        this.cycleOffsetMaxS = b.cycleOffsetMaxS;
        this.repSettleS = b.repSettleS;
        this.velocityGain = b.velocityGain;
        this.knotSmoothS = b.knotSmoothS;
        this.knotAccStd = b.knotAccStd;
        this.knotWindowS = b.knotWindowS;
        this.relaxKnotSmoothS = b.relaxKnotSmoothS;
        this.relaxKnotAccStd = b.relaxKnotAccStd;
        this.relaxKnotTolM = b.relaxKnotTolM;
        this.referenceRomM = b.referenceRomM;
        this.maxReportDelayS = b.maxReportDelayS;
        this.trimRackSpike = b.trimRackSpike;
        this.peakGain = b.peakGain;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private double calibrationWindowS = 2.0;
        private double orientationAlpha = 0.98;
        private double minPeakHeight = 0.35;
        private double minRepDistanceS = 2.5;
        private double minRepDurationS = 0.0;
        private double calibStillGyroStd = 1.0;
        private double calibStillAccStd = 0.005;
        private double minRomM = 0.10;
        private double maxRomM = 1.20;
        private double repEndFraction = 0.15;
        private double maxRepGyroDps = 175.0;
        private double cycleOffsetMaxS = 0.0;
        private double repSettleS = 0.1;
        private double velocityGain = 1.0;
        private double knotSmoothS = 0.0;
        private double knotAccStd = 0.2;
        private double knotWindowS = 0.6;
        private double relaxKnotSmoothS = 0.0;
        private double relaxKnotAccStd = 0.0;
        private double relaxKnotTolM = 0.0;
        private double referenceRomM = 0.0;
        private double maxReportDelayS = 0.0;
        private boolean trimRackSpike = false;
        private double peakGain = 1.0;

        public Builder orientationAlpha(double v) {
            this.orientationAlpha = v;
            return this;
        }

        public Builder minPeakHeight(double v) {
            this.minPeakHeight = v;
            return this;
        }

        public Builder minRepDistanceS(double v) {
            this.minRepDistanceS = v;
            return this;
        }

        public Builder minRepDurationS(double v) {
            this.minRepDurationS = v;
            return this;
        }

        public Builder rom(double minM, double maxM){
            this.minRomM = minM;
            this.maxRomM = maxM;
            return this;
        }

        public Builder repEndFraction(double v){
            this.repEndFraction = v;
            return this;
        }

        public Builder cycleOffsetMaxS(double s){
            this.cycleOffsetMaxS = s;
            return this;
        }

        public Builder repSettleS(double s){
            this.repSettleS = s;
            return this;
        }

        public Builder velocityGain(double g){
            this.velocityGain = g;
            return this;
        }

        public Builder knots(double smoothS, double accStd, double windowS){
            this.knotSmoothS = smoothS;
            this.knotAccStd = accStd;
            this.knotWindowS = windowS;
            return this;
        }

        public Builder relaxedKnots(double smoothS, double accStd, double tolM){
            this.relaxKnotSmoothS = smoothS;
            this.relaxKnotAccStd = accStd;
            this.relaxKnotTolM = tolM;
            return this;
        }

        public Builder maxRepGyro(double dps){
            this.maxRepGyroDps = dps;
            return this;
        }

        public Builder referenceRom(double m) {
            this.referenceRomM = m;
            return this;
        }

        public Builder maxReportDelay(double s){
            this.maxReportDelayS = s;
            return this;
        }

        public Builder trimRackSpike(boolean on){
            this.trimRackSpike = on;
            return this;
        }

        public Builder peakGain(double g){
            this.peakGain = g;
            return this;
        }

        public LiftParameters build() {
            return new LiftParameters(this);
        }
    }
}