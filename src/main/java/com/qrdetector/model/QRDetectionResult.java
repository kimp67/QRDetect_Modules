package com.qrdetector.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.awt.Point;
import java.util.Arrays;

/**
 * QR 코드 감지 결과를 담는 데이터 모델.
 * ZXing 이 반환하는 네 꼭짓점(ResultPoint) 을 기반으로
 * 중심 좌표, 회전 각도, 크기(경계 박스 대각선)를 계산한다.
 */
public class QRDetectionResult {

    /** 원본 이미지 파일명 (경로 포함 가능) */
    private final String imageSource;

    /** QR 코드가 담고 있는 텍스트 데이터 */
    private final String qrData;

    /**
     * ZXing ResultPoint 좌표 배열 (최대 4점).
     * points[0] = bottom-left finder pattern
     * points[1] = top-left  finder pattern
     * points[2] = top-right finder pattern
     * points[3] = alignment pattern (버전에 따라 없을 수도 있음)
     */
    private final float[] cornerX;
    private final float[] cornerY;

    /** QR 코드 중심 좌표 (픽셀) */
    private final double centerX;
    private final double centerY;

    /**
     * QR 코드 회전 각도 (도, Degree).
     *  0°   = 정방향  (상단이 위)
     *  90°  = 시계방향 90° 회전
     * -90°  = 반시계방향 90° 회전
     * 180°  = 180° 회전
     * 범위: (-180, 180]
     */
    private final double rotationAngleDeg;

    /**
     * QR 코드의 추정 크기.
     * top-left ~ top-right finder pattern 간 거리(픽셀)로 계산.
     */
    private final double estimatedSizePx;

    /** 타임스탬프 (System.currentTimeMillis()) */
    private final long timestampMs;

    /**
     * QR 코드 디코딩(문자열 추출)에 걸린 시간 (밀리초).
     * ZXing decode() 호출 구간만 측정한다.
     */
    private final long qrDecodingTimeMs;

    /**
     * 네 꼭짓점(ResultPoint) 좌표를 확정하는 데 걸린 시간 (밀리초).
     * 스케일 보정·중심 계산·각도 계산 등 buildResult() 구간을 측정한다.
     */
    private final long cornerDetectionTimeMs;

    /**
     * 전체 감지 소요 시간 (밀리초).
     * = 전처리 + 디코딩 + 좌표 계산의 합산.
     */
    private final long totalDetectionTimeMs;

    /** 이미지 해상도 */
    private final int imageWidth;
    private final int imageHeight;

    @JsonCreator
    public QRDetectionResult(
            @JsonProperty("imageSource")        String  imageSource,
            @JsonProperty("qrData")             String  qrData,
            @JsonProperty("cornerX")            float[] cornerX,
            @JsonProperty("cornerY")            float[] cornerY,
            @JsonProperty("centerX")            double  centerX,
            @JsonProperty("centerY")            double  centerY,
            @JsonProperty("rotationAngleDeg")   double  rotationAngleDeg,
            @JsonProperty("estimatedSizePx")    double  estimatedSizePx,
            @JsonProperty("timestampMs")        long    timestampMs,
            @JsonProperty("qrDecodingTimeMs")   long    qrDecodingTimeMs,
            @JsonProperty("cornerDetectionTimeMs") long cornerDetectionTimeMs,
            @JsonProperty("totalDetectionTimeMs")  long totalDetectionTimeMs,
            @JsonProperty("imageWidth")         int     imageWidth,
            @JsonProperty("imageHeight")        int     imageHeight) {

        this.imageSource           = imageSource;
        this.qrData                = qrData;
        this.cornerX               = cornerX != null ? cornerX.clone() : new float[0];
        this.cornerY               = cornerY != null ? cornerY.clone() : new float[0];
        this.centerX               = centerX;
        this.centerY               = centerY;
        this.rotationAngleDeg      = rotationAngleDeg;
        this.estimatedSizePx       = estimatedSizePx;
        this.timestampMs           = timestampMs;
        this.qrDecodingTimeMs      = qrDecodingTimeMs;
        this.cornerDetectionTimeMs = cornerDetectionTimeMs;
        this.totalDetectionTimeMs  = totalDetectionTimeMs;
        this.imageWidth            = imageWidth;
        this.imageHeight           = imageHeight;
    }

    /* ── Getters ──────────────────────────────────────────── */

    public String  getImageSource()           { return imageSource; }
    public String  getQrData()                { return qrData; }
    public float[] getCornerX()               { return cornerX.clone(); }
    public float[] getCornerY()               { return cornerY.clone(); }
    public double  getCenterX()               { return centerX; }
    public double  getCenterY()               { return centerY; }
    public double  getRotationAngleDeg()      { return rotationAngleDeg; }
    public double  getEstimatedSizePx()       { return estimatedSizePx; }
    public long    getTimestampMs()           { return timestampMs; }
    public long    getQrDecodingTimeMs()      { return qrDecodingTimeMs; }
    public long    getCornerDetectionTimeMs() { return cornerDetectionTimeMs; }
    public long    getTotalDetectionTimeMs()  { return totalDetectionTimeMs; }
    public int     getImageWidth()            { return imageWidth; }
    public int     getImageHeight()           { return imageHeight; }

    /**
     * 화면 내 정규화 중심 좌표 (0.0 ~ 1.0).
     */
    public double getNormalizedCenterX() {
        return imageWidth  > 0 ? centerX / imageWidth  : 0.0;
    }
    public double getNormalizedCenterY() {
        return imageHeight > 0 ? centerY / imageHeight : 0.0;
    }

    @Override
    public String toString() {
        return String.format(
            "QRDetectionResult{data='%s', center=(%.1f,%.1f), angle=%.2f°, size=%.1fpx, " +
            "total=%dms (decode=%dms, corner=%dms), ts=%d}",
            qrData, centerX, centerY, rotationAngleDeg, estimatedSizePx,
            totalDetectionTimeMs, qrDecodingTimeMs, cornerDetectionTimeMs, timestampMs);
    }
}
