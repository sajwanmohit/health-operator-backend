package com.k8s.healthoperator.domain.model;

public record HealthScore(
    double value,
    double cpuScore,
    double memoryScore,
    double restartScore,
    double probeScore,
    double errorRateScore,
    double latencyScore,
    double nodeHealthScore,
    HealthLevel level
) {
    public static HealthScoreBuilder builder() {
        return new HealthScoreBuilder();
    }

    public enum HealthLevel {
        CRITICAL(0, 30),
        UNHEALTHY(30, 60),
        DEGRADED(60, 80),
        HEALTHY(80, 90),
        EXCELLENT(90, 100);

        private final double min;
        private final double max;

        HealthLevel(double min, double max) {
            this.min = min;
            this.max = max;
        }

        public static HealthLevel fromScore(double score) {
            for (HealthLevel level : values()) {
                if (score >= level.min && score < level.max) {
                    return level;
                }
            }
            return EXCELLENT;
        }
    }

    public static class HealthScoreBuilder {
        private double cpuScore;
        private double memoryScore;
        private double restartScore;
        private double probeScore;
        private double errorRateScore;
        private double latencyScore;
        private double nodeHealthScore;

        HealthScoreBuilder() {}

        public HealthScoreBuilder cpuScore(double cpuScore) { this.cpuScore = cpuScore; return this; }
        public HealthScoreBuilder memoryScore(double memoryScore) { this.memoryScore = memoryScore; return this; }
        public HealthScoreBuilder restartScore(double restartScore) { this.restartScore = restartScore; return this; }
        public HealthScoreBuilder probeScore(double probeScore) { this.probeScore = probeScore; return this; }
        public HealthScoreBuilder errorRateScore(double errorRateScore) { this.errorRateScore = errorRateScore; return this; }
        public HealthScoreBuilder latencyScore(double latencyScore) { this.latencyScore = latencyScore; return this; }
        public HealthScoreBuilder nodeHealthScore(double nodeHealthScore) { this.nodeHealthScore = nodeHealthScore; return this; }

        public HealthScore build() {
            // Weights: CPU 20%, Memory 20%, Restart 20%, Probe 20%, ErrorRate 10%, Latency 10%
            double value = (cpuScore * 0.20)
                         + (memoryScore * 0.20)
                         + (restartScore * 0.20)
                         + (probeScore * 0.20)
                         + (errorRateScore * 0.10)
                         + (latencyScore * 0.10)
                         + (nodeHealthScore * 0.0); // node health is a modifier

            // Node health acts as a multiplier (0.8-1.2)
            double nodeModifier = 0.8 + (nodeHealthScore / 100.0) * 0.4;
            value = Math.min(100, Math.max(0, value * nodeModifier));

            return new HealthScore(
                Math.round(value * 100.0) / 100.0,
                cpuScore, memoryScore, restartScore, probeScore,
                errorRateScore, latencyScore, nodeHealthScore,
                HealthLevel.fromScore(value)
            );
        }
    }
}
