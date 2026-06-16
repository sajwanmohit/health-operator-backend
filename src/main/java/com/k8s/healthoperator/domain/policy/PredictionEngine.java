package com.k8s.healthoperator.domain.policy;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.IntStream;

@Component
@Slf4j
public class PredictionEngine {

    private static final double DEFAULT_SMOOTHING_FACTOR = 0.3;
    private static final int DEFAULT_WINDOW_SIZE = 10;
    private static final double ANOMALY_THRESHOLD = 2.0;

    public record PredictionResult(
        double predictedValue,
        double upperBound,
        double lowerBound,
        TrendDirection trend,
        double confidence,
        List<Double> forecast
    ) {}

    public enum TrendDirection {
        UP, DOWN, STABLE, VOLATILE
    }

    public double simpleMovingAverage(List<Double> values, int window) {
        if (values.isEmpty()) return 0;
        int actualWindow = Math.min(window, values.size());
        return values.subList(values.size() - actualWindow, values.size()).stream()
            .mapToDouble(Double::doubleValue)
            .average()
            .orElse(0);
    }

    public double weightedMovingAverage(List<Double> values, List<Double> weights) {
        if (values.size() != weights.size() || values.isEmpty()) return 0;
        double weightedSum = IntStream.range(0, values.size())
            .mapToDouble(i -> values.get(i) * weights.get(i))
            .sum();
        double weightSum = weights.stream().mapToDouble(Double::doubleValue).sum();
        return weightSum == 0 ? 0 : weightedSum / weightSum;
    }

    public double exponentialSmoothing(List<Double> values, double alpha) {
        if (values.isEmpty()) return 0;
        double smoothed = values.get(0);
        for (int i = 1; i < values.size(); i++) {
            smoothed = alpha * values.get(i) + (1 - alpha) * smoothed;
        }
        return smoothed;
    }

    public PredictionResult predict(List<Double> historicalValues, int forecastHorizon) {
        if (historicalValues.isEmpty()) {
            return new PredictionResult(0, 0, 0, TrendDirection.STABLE, 0, List.of());
        }

        double smoothed = exponentialSmoothing(historicalValues, DEFAULT_SMOOTHING_FACTOR);
        double movingAvg = simpleMovingAverage(historicalValues, DEFAULT_WINDOW_SIZE);
        double predictedValue = (smoothed + movingAvg) / 2.0;

        double stdDev = calculateStdDev(historicalValues);
        double upperBound = predictedValue + ANOMALY_THRESHOLD * stdDev;
        double lowerBound = Math.max(0, predictedValue - ANOMALY_THRESHOLD * stdDev);

        TrendDirection trend = detectTrend(historicalValues);
        double confidence = calculateConfidence(stdDev, predictedValue);

        List<Double> forecast = new ArrayList<>();
        double current = predictedValue;
        for (int i = 0; i < forecastHorizon; i++) {
            current = current * (1 + (trend == TrendDirection.UP ? 0.02 : trend == TrendDirection.DOWN ? -0.02 : 0));
            forecast.add(Math.max(0, current));
        }

        return new PredictionResult(predictedValue, upperBound, lowerBound, trend, confidence, forecast);
    }

    TrendDirection detectTrend(List<Double> values) {
        if (values.size() < 3) return TrendDirection.STABLE;
        int n = values.size();
        double firstHalf = values.subList(0, n / 2).stream().mapToDouble(d -> d).average().orElse(0);
        double secondHalf = values.subList(n / 2, n).stream().mapToDouble(d -> d).average().orElse(0);

        double change = (secondHalf - firstHalf) / Math.max(firstHalf, 0.01);
        double volatility = calculateStdDev(values) / Math.max(simpleMovingAverage(values, n), 0.01);

        if (volatility > 0.5) return TrendDirection.VOLATILE;
        if (change > 0.1) return TrendDirection.UP;
        if (change < -0.1) return TrendDirection.DOWN;
        return TrendDirection.STABLE;
    }

    double calculateConfidence(double stdDev, double mean) {
        if (mean == 0) return 0;
        double cv = stdDev / mean;
        return Math.max(0, Math.min(100, (1 - cv) * 100));
    }

    public double detectAnomaly(double currentValue, List<Double> historicalValues) {
        if (historicalValues.isEmpty()) return 0;
        double mean = historicalValues.stream().mapToDouble(d -> d).average().orElse(0);
        double stdDev = calculateStdDev(historicalValues);
        if (stdDev == 0) return 0;
        return Math.abs(currentValue - mean) / stdDev;
    }

    double calculateStdDev(List<Double> values) {
        if (values.size() < 2) return 0;
        double mean = values.stream().mapToDouble(d -> d).average().orElse(0);
        double variance = values.stream()
            .mapToDouble(d -> Math.pow(d - mean, 2))
            .average()
            .orElse(0);
        return Math.sqrt(variance);
    }
}
