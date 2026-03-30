package com.qrdetector.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 연속된 두 프레임 간의 QR 코드 움직임 이벤트.
 *
 * <pre>
 *  ┌─────────────────────────────────────────────────────────┐
 *  │ Frame N-1  →  Frame N                                   │
 *  │                                                          │
 *  │  TRANSLATION  : 화면 상의 수평·수직 이동 (픽셀)           │
 *  │  VERTICAL     : 상하 이동 (양수 = 아래, 음수 = 위)        │
 *  │  ROTATION     : 회전 각도 변화 (도)                       │
 *  │  SCALE        : 크기 비율 변화 (1.0 = 변화 없음)          │
 *  └─────────────────────────────────────────────────────────┘
 * </pre>
 */
public class QRMotionEvent {

    /** 이전 프레임 결과 */
    private final QRDetectionResult prevResult;

    /** 현재 프레임 결과 */
    private final QRDetectionResult currResult;

    /* ── 움직임 수치 ───────────────────────────────────────── */

    /** X축 이동량 (픽셀, 양수=오른쪽) */
    private final double deltaX;

    /** Y축 이동량 (픽셀, 양수=아래쪽) */
    private final double deltaY;

    /** 수평 이동 거리 (픽셀, 절대값) */
    private final double horizontalMovePx;

    /** 수직 이동 거리 (픽셀, 절대값) */
    private final double verticalMovePx;

    /** 전체 이동 거리 (픽셀) */
    private final double totalMovePx;

    /** 회전 변화량 (도, 양수=시계방향) */
    private final double rotationDeltaDeg;

    /** 크기 변화 비율 (currSize / prevSize) */
    private final double scaleRatio;

    /** 경과 시간 (ms) */
    private final long elapsedMs;

    /* ── 움직임 분류 ───────────────────────────────────────── */

    /** 감지된 움직임 유형 집합 */
    private final MotionType[] motionTypes;

    /** 움직임 방향 (8방향 + NONE) */
    private final Direction primaryDirection;

    /** 회전 방향 */
    private final RotationDirection rotationDirection;

    /* ── Enum 정의 ─────────────────────────────────────────── */

    public enum MotionType {
        NONE,               // 움직임 없음
        TRANSLATION,        // 화면 내 위치 이동
        VERTICAL_UP,        // 위쪽 이동
        VERTICAL_DOWN,      // 아래쪽 이동
        HORIZONTAL_LEFT,    // 왼쪽 이동
        HORIZONTAL_RIGHT,   // 오른쪽 이동
        ROTATION_CW,        // 시계방향 회전
        ROTATION_CCW,       // 반시계방향 회전
        SCALE_UP,           // 크기 증가 (카메라 접근)
        SCALE_DOWN          // 크기 감소 (카메라 이탈)
    }

    public enum Direction {
        NONE,
        UP, DOWN, LEFT, RIGHT,
        UP_LEFT, UP_RIGHT,
        DOWN_LEFT, DOWN_RIGHT
    }

    public enum RotationDirection {
        NONE,
        CLOCKWISE,
        COUNTER_CLOCKWISE
    }

    @JsonCreator
    public QRMotionEvent(
            @JsonProperty("prevResult")       QRDetectionResult prevResult,
            @JsonProperty("currResult")       QRDetectionResult currResult,
            @JsonProperty("deltaX")           double deltaX,
            @JsonProperty("deltaY")           double deltaY,
            @JsonProperty("horizontalMovePx") double horizontalMovePx,
            @JsonProperty("verticalMovePx")   double verticalMovePx,
            @JsonProperty("totalMovePx")      double totalMovePx,
            @JsonProperty("rotationDeltaDeg") double rotationDeltaDeg,
            @JsonProperty("scaleRatio")       double scaleRatio,
            @JsonProperty("elapsedMs")        long   elapsedMs,
            @JsonProperty("motionTypes")      MotionType[] motionTypes,
            @JsonProperty("primaryDirection") Direction primaryDirection,
            @JsonProperty("rotationDirection") RotationDirection rotationDirection) {

        this.prevResult        = prevResult;
        this.currResult        = currResult;
        this.deltaX            = deltaX;
        this.deltaY            = deltaY;
        this.horizontalMovePx  = horizontalMovePx;
        this.verticalMovePx    = verticalMovePx;
        this.totalMovePx       = totalMovePx;
        this.rotationDeltaDeg  = rotationDeltaDeg;
        this.scaleRatio        = scaleRatio;
        this.elapsedMs         = elapsedMs;
        this.motionTypes       = motionTypes != null ? motionTypes.clone() : new MotionType[]{MotionType.NONE};
        this.primaryDirection  = primaryDirection  != null ? primaryDirection  : Direction.NONE;
        this.rotationDirection = rotationDirection != null ? rotationDirection : RotationDirection.NONE;
    }

    /* ── Getters ──────────────────────────────────────────── */

    public QRDetectionResult getPrevResult()       { return prevResult; }
    public QRDetectionResult getCurrResult()       { return currResult; }
    public double getDeltaX()                      { return deltaX; }
    public double getDeltaY()                      { return deltaY; }
    public double getHorizontalMovePx()            { return horizontalMovePx; }
    public double getVerticalMovePx()              { return verticalMovePx; }
    public double getTotalMovePx()                 { return totalMovePx; }
    public double getRotationDeltaDeg()            { return rotationDeltaDeg; }
    public double getScaleRatio()                  { return scaleRatio; }
    public long   getElapsedMs()                   { return elapsedMs; }
    public MotionType[] getMotionTypes()           { return motionTypes.clone(); }
    public Direction getPrimaryDirection()         { return primaryDirection; }
    public RotationDirection getRotationDirection(){ return rotationDirection; }

    /** 특정 MotionType 이 포함됐는지 확인 */
    public boolean hasMotionType(MotionType type) {
        for (MotionType t : motionTypes) {
            if (t == type) return true;
        }
        return false;
    }

    /** 움직임이 전혀 없는지 확인 */
    public boolean isStationary() {
        return motionTypes.length == 1 && motionTypes[0] == MotionType.NONE;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("QRMotionEvent{");
        sb.append(String.format("dX=%.1f, dY=%.1f, ", deltaX, deltaY));
        sb.append(String.format("rot=%.2f°, scale=%.3f, ", rotationDeltaDeg, scaleRatio));
        sb.append(String.format("dir=%s, rotDir=%s, ", primaryDirection, rotationDirection));
        sb.append("types=[");
        for (int i = 0; i < motionTypes.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(motionTypes[i]);
        }
        sb.append("]}");
        return sb.toString();
    }
}
