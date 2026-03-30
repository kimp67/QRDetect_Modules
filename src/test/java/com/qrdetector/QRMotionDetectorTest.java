package com.qrdetector;

import com.qrdetector.analyzer.QRMotionAnalyzer;
import com.qrdetector.detector.QRCodeDetector;
import com.qrdetector.model.QRDetectionResult;
import com.qrdetector.model.QRMotionEvent;
import com.qrdetector.model.QRMotionEvent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * QR 코드 감지 및 움직임 분석 단위 테스트.
 *
 * <p>실제 ZXing 디코더는 이미지가 필요하므로,
 * 여기서는 {@link QRDetectionResult} 를 직접 구성하여
 * {@link QRMotionAnalyzer} 의 로직을 집중적으로 검증한다.</p>
 */
@DisplayName("QR Motion Detector Unit Tests")
class QRMotionDetectorTest {

    private QRMotionAnalyzer analyzer;

    @BeforeEach
    void setUp() {
        // 임계값: 이동 5px, 회전 2°, 크기 5%
        analyzer = new QRMotionAnalyzer(5.0, 2.0, 0.05);
    }

    /* ════════════════════════════════════════════════════════
     *  헬퍼: QRDetectionResult 팩토리
     * ════════════════════════════════════════════════════════ */

    /**
     * 테스트용 QRDetectionResult 생성.
     *
     * @param cx          중심 X
     * @param cy          중심 Y
     * @param rotDeg      회전 각도
     * @param sizePx      크기(픽셀)
     * @param timestampMs 타임스탬프
     */
    private static QRDetectionResult makeResult(
            double cx, double cy, double rotDeg, double sizePx, long timestampMs) {

        // 세 finder pattern 좌표를 회전·이동으로 계산
        double r    = sizePx / 2.0;
        double rad  = Math.toRadians(rotDeg);
        // TL(1), TR(2), BL(0)
        float tlX = (float)(cx - r * Math.cos(rad) + r * Math.sin(rad));
        float tlY = (float)(cy - r * Math.sin(rad) - r * Math.cos(rad));
        float trX = (float)(cx + r * Math.cos(rad) + r * Math.sin(rad));
        float trY = (float)(cy + r * Math.sin(rad) - r * Math.cos(rad));
        float blX = (float)(cx - r * Math.cos(rad) - r * Math.sin(rad));
        float blY = (float)(cy - r * Math.sin(rad) + r * Math.cos(rad));

        return new QRDetectionResult(
                "test_image.png",
                "TEST_QR_DATA",
                new float[]{blX, tlX, trX},
                new float[]{blY, tlY, trY},
                cx, cy,
                rotDeg, sizePx,
                timestampMs,
                1920, 1080
        );
    }

    /* ════════════════════════════════════════════════════════
     *  1. QRDetectionResult 기본 검증
     * ════════════════════════════════════════════════════════ */

    @Test
    @DisplayName("QRDetectionResult: 정규화 좌표 계산")
    void testNormalizedCoordinates() {
        QRDetectionResult r = makeResult(960.0, 540.0, 0.0, 200.0, 1000L);
        assertEquals(0.5, r.getNormalizedCenterX(), 1e-6, "X 정규화 중심=0.5 (960/1920)");
        assertEquals(0.5, r.getNormalizedCenterY(), 1e-6, "Y 정규화 중심=0.5 (540/1080)");
    }

    @Test
    @DisplayName("QRDetectionResult: 상단 좌측 중심 좌표")
    void testTopLeftCenter() {
        QRDetectionResult r = makeResult(100.0, 100.0, 0.0, 100.0, 1000L);
        assertTrue(r.getNormalizedCenterX() < 0.2);
        assertTrue(r.getNormalizedCenterY() < 0.2);
    }

    /* ════════════════════════════════════════════════════════
     *  2. 정지 상태 (No Motion)
     * ════════════════════════════════════════════════════════ */

    @Test
    @DisplayName("정지 상태: 움직임 없음 (NONE)")
    void testNoMotion() {
        QRDetectionResult prev = makeResult(500.0, 400.0, 10.0, 200.0, 1000L);
        QRDetectionResult curr = makeResult(500.0, 400.0, 10.0, 200.0, 1033L);

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);
        assertTrue(event.isStationary(), "동일 위치·각도·크기 → NONE");
        assertEquals(Direction.NONE, event.getPrimaryDirection());
        assertEquals(RotationDirection.NONE, event.getRotationDirection());
    }

    /* ════════════════════════════════════════════════════════
     *  3. 위치 이동 테스트
     * ════════════════════════════════════════════════════════ */

    @ParameterizedTest(name = "이동: dX={0} dY={1} → 방향={2}")
    @CsvSource({
        "100,   0, RIGHT",
        "-100,  0, LEFT",
        "0,   100, DOWN",
        "0,  -100, UP",
        "100, 100, DOWN_RIGHT",
        "-100,-100, UP_LEFT",
        "100, -100, UP_RIGHT",
        "-100, 100, DOWN_LEFT"
    })
    @DisplayName("8방향 이동 감지")
    void testTranslation(double dx, double dy, String expectedDir) {
        QRDetectionResult prev = makeResult(500.0, 400.0,  0.0, 200.0, 1000L);
        QRDetectionResult curr = makeResult(500.0 + dx, 400.0 + dy, 0.0, 200.0, 1033L);

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);
        assertTrue(event.hasMotionType(MotionType.TRANSLATION), "TRANSLATION 감지됨");
        assertEquals(Direction.valueOf(expectedDir), event.getPrimaryDirection(),
                     String.format("dX=%.0f dY=%.0f → %s", dx, dy, expectedDir));
    }

    @Test
    @DisplayName("수직 상향 이동 감지 (VERTICAL_UP)")
    void testVerticalMoveUp() {
        QRDetectionResult prev = makeResult(960.0, 600.0, 0.0, 200.0, 1000L);
        QRDetectionResult curr = makeResult(960.0, 450.0, 0.0, 200.0, 1033L); // Y 감소 = 위

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);
        assertTrue(event.hasMotionType(MotionType.VERTICAL_UP),  "VERTICAL_UP 감지");
        assertFalse(event.hasMotionType(MotionType.VERTICAL_DOWN), "VERTICAL_DOWN 미감지");
        assertEquals(Direction.UP, event.getPrimaryDirection());
        assertEquals(-150.0, event.getDeltaY(), 0.1);
    }

    @Test
    @DisplayName("수직 하향 이동 감지 (VERTICAL_DOWN)")
    void testVerticalMoveDown() {
        QRDetectionResult prev = makeResult(960.0, 300.0, 0.0, 200.0, 1000L);
        QRDetectionResult curr = makeResult(960.0, 500.0, 0.0, 200.0, 1033L);

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);
        assertTrue(event.hasMotionType(MotionType.VERTICAL_DOWN), "VERTICAL_DOWN 감지");
        assertEquals(Direction.DOWN, event.getPrimaryDirection());
        assertEquals(200.0, event.getDeltaY(), 0.1);
    }

    @Test
    @DisplayName("이동 임계값 이하: 미감지")
    void testBelowMovementThreshold() {
        // 임계값 5px 미만인 3px 이동
        QRDetectionResult prev = makeResult(500.0, 400.0, 0.0, 200.0, 1000L);
        QRDetectionResult curr = makeResult(502.0, 401.0, 0.0, 200.0, 1033L);

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);
        assertTrue(event.isStationary(), "3px 이동은 5px 임계값 미만 → NONE");
    }

    /* ════════════════════════════════════════════════════════
     *  4. 회전 감지 테스트
     * ════════════════════════════════════════════════════════ */

    @Test
    @DisplayName("시계방향 회전 (ROTATION_CW)")
    void testRotationClockwise() {
        QRDetectionResult prev = makeResult(960.0, 540.0,  0.0, 200.0, 1000L);
        QRDetectionResult curr = makeResult(960.0, 540.0, 30.0, 200.0, 1033L);

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);
        assertTrue(event.hasMotionType(MotionType.ROTATION_CW), "ROTATION_CW 감지");
        assertFalse(event.hasMotionType(MotionType.ROTATION_CCW), "ROTATION_CCW 미감지");
        assertEquals(RotationDirection.CLOCKWISE, event.getRotationDirection());
        assertEquals(30.0, event.getRotationDeltaDeg(), 0.1);
    }

    @Test
    @DisplayName("반시계방향 회전 (ROTATION_CCW)")
    void testRotationCounterClockwise() {
        QRDetectionResult prev = makeResult(960.0, 540.0,   0.0, 200.0, 1000L);
        QRDetectionResult curr = makeResult(960.0, 540.0, -45.0, 200.0, 1033L);

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);
        assertTrue(event.hasMotionType(MotionType.ROTATION_CCW), "ROTATION_CCW 감지");
        assertEquals(RotationDirection.COUNTER_CLOCKWISE, event.getRotationDirection());
        assertEquals(-45.0, event.getRotationDeltaDeg(), 0.1);
    }

    @Test
    @DisplayName("회전 경계값: 180° → -180° 래핑")
    void testRotationWrapping() {
        // 175° → -175° 변화: 실제 회전은 +10° (175° CW)
        QRDetectionResult prev = makeResult(960.0, 540.0, 175.0, 200.0, 1000L);
        QRDetectionResult curr = makeResult(960.0, 540.0, -175.0, 200.0, 1033L);

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);
        // 175 → -175 의 차이는 -350°, 정규화하면 +10°
        assertEquals(10.0, event.getRotationDeltaDeg(), 0.5,
                "175° → -175° = +10° 회전 (래핑 처리)");
        assertEquals(RotationDirection.CLOCKWISE, event.getRotationDirection());
    }

    @Test
    @DisplayName("회전 임계값 이하: 미감지")
    void testBelowRotationThreshold() {
        QRDetectionResult prev = makeResult(960.0, 540.0, 0.0, 200.0, 1000L);
        QRDetectionResult curr = makeResult(960.0, 540.0, 1.0, 200.0, 1033L); // 1° < 2° 임계값

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);
        assertFalse(event.hasMotionType(MotionType.ROTATION_CW),
                "1° 회전은 2° 임계값 미만 → ROTATION_CW 미감지");
    }

    /* ════════════════════════════════════════════════════════
     *  5. 크기(Scale) 감지 테스트
     * ════════════════════════════════════════════════════════ */

    @Test
    @DisplayName("크기 증가: QR 카메라 접근 (SCALE_UP)")
    void testScaleUp() {
        QRDetectionResult prev = makeResult(960.0, 540.0, 0.0, 200.0, 1000L);
        QRDetectionResult curr = makeResult(960.0, 540.0, 0.0, 240.0, 1033L); // 20% 증가

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);
        assertTrue(event.hasMotionType(MotionType.SCALE_UP), "SCALE_UP 감지");
        assertFalse(event.hasMotionType(MotionType.SCALE_DOWN));
        assertEquals(240.0 / 200.0, event.getScaleRatio(), 0.01);
    }

    @Test
    @DisplayName("크기 감소: QR 카메라 이탈 (SCALE_DOWN)")
    void testScaleDown() {
        QRDetectionResult prev = makeResult(960.0, 540.0, 0.0, 200.0, 1000L);
        QRDetectionResult curr = makeResult(960.0, 540.0, 0.0, 150.0, 1033L); // 25% 감소

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);
        assertTrue(event.hasMotionType(MotionType.SCALE_DOWN), "SCALE_DOWN 감지");
        assertEquals(150.0 / 200.0, event.getScaleRatio(), 0.01);
    }

    /* ════════════════════════════════════════════════════════
     *  6. 복합 움직임 테스트
     * ════════════════════════════════════════════════════════ */

    @Test
    @DisplayName("복합: 이동 + 회전 + 크기 변화 동시 감지")
    void testCombinedMotion() {
        QRDetectionResult prev = makeResult(500.0, 400.0,   0.0, 200.0, 1000L);
        QRDetectionResult curr = makeResult(650.0, 300.0, -30.0, 250.0, 1033L);

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);

        assertTrue(event.hasMotionType(MotionType.TRANSLATION),    "TRANSLATION 감지");
        assertTrue(event.hasMotionType(MotionType.HORIZONTAL_RIGHT), "RIGHT 이동 감지");
        assertTrue(event.hasMotionType(MotionType.VERTICAL_UP),    "UP 이동 감지");
        assertTrue(event.hasMotionType(MotionType.ROTATION_CCW),   "CCW 회전 감지");
        assertTrue(event.hasMotionType(MotionType.SCALE_UP),       "SCALE_UP 감지");

        assertEquals(150.0, event.getDeltaX(), 0.1);
        assertEquals(-100.0, event.getDeltaY(), 0.1);
        assertEquals(-30.0, event.getRotationDeltaDeg(), 0.1);
        assertEquals(250.0 / 200.0, event.getScaleRatio(), 0.01);
    }

    /* ════════════════════════════════════════════════════════
     *  7. 시퀀스 분석 테스트
     * ════════════════════════════════════════════════════════ */

    @Test
    @DisplayName("시퀀스: 5프레임 연속 이동 분석")
    void testSequenceAnalysis() {
        List<QRDetectionResult> frames = Arrays.asList(
            makeResult(200.0, 540.0, 0.0, 200.0, 0L),
            makeResult(300.0, 540.0, 0.0, 200.0, 33L),
            makeResult(400.0, 540.0, 0.0, 200.0, 66L),
            makeResult(500.0, 540.0, 0.0, 200.0, 99L),
            makeResult(600.0, 540.0, 0.0, 200.0, 132L)
        );

        List<QRMotionEvent> events = analyzer.analyzeSequence(frames);
        assertEquals(4, events.size(), "5프레임 → 4개 이벤트");

        for (QRMotionEvent e : events) {
            assertEquals(Direction.RIGHT, e.getPrimaryDirection(), "모두 오른쪽 이동");
            assertEquals(100.0, e.getDeltaX(), 0.1);
        }
    }

    @Test
    @DisplayName("시퀀스: 회전 애니메이션 분석")
    void testRotationSequence() {
        List<QRDetectionResult> frames = Arrays.asList(
            makeResult(960.0, 540.0,  0.0, 200.0, 0L),
            makeResult(960.0, 540.0, 30.0, 200.0, 33L),
            makeResult(960.0, 540.0, 60.0, 200.0, 66L),
            makeResult(960.0, 540.0, 90.0, 200.0, 99L)
        );

        List<QRMotionEvent> events = analyzer.analyzeSequence(frames);
        assertEquals(3, events.size());

        for (QRMotionEvent e : events) {
            assertEquals(RotationDirection.CLOCKWISE, e.getRotationDirection());
            assertEquals(30.0, e.getRotationDeltaDeg(), 0.5);
        }
    }

    @Test
    @DisplayName("시퀀스: null 입력 처리")
    void testSequenceNullInput() {
        List<QRMotionEvent> result = analyzer.analyzeSequence(null);
        assertNotNull(result);
        assertTrue(result.isEmpty(), "null 입력 → 빈 목록");
    }

    @Test
    @DisplayName("시퀀스: 단일 프레임 입력")
    void testSequenceSingleFrame() {
        List<QRDetectionResult> frames = List.of(
            makeResult(960.0, 540.0, 0.0, 200.0, 0L)
        );
        List<QRMotionEvent> result = analyzer.analyzeSequence(frames);
        assertTrue(result.isEmpty(), "단일 프레임 → 이벤트 없음");
    }

    /* ════════════════════════════════════════════════════════
     *  8. analyze null 안전성 테스트
     * ════════════════════════════════════════════════════════ */

    @Test
    @DisplayName("analyze: prev=null → null 반환")
    void testAnalyzeNullPrev() {
        QRDetectionResult curr = makeResult(960.0, 540.0, 0.0, 200.0, 1000L);
        assertNull(analyzer.analyze(null, curr));
    }

    @Test
    @DisplayName("analyze: curr=null → null 반환")
    void testAnalyzeNullCurr() {
        QRDetectionResult prev = makeResult(960.0, 540.0, 0.0, 200.0, 1000L);
        assertNull(analyzer.analyze(prev, null));
    }

    /* ════════════════════════════════════════════════════════
     *  9. QRCodeDetector 파라미터 검증
     * ════════════════════════════════════════════════════════ */

    @Test
    @DisplayName("QRCodeDetector: 기본 파라미터 검증")
    void testDetectorDefaultParams() {
        QRCodeDetector detector = new QRCodeDetector();
        assertEquals(5.0, detector.getMovementThresholdPx(),  0.001);
        assertEquals(2.0, detector.getRotationThresholdDeg(), 0.001);
    }

    @Test
    @DisplayName("QRCodeDetector: 파일 없음 → null 반환")
    void testDetectorNullFile() {
        QRCodeDetector detector = new QRCodeDetector();
        assertNull(detector.detect((java.io.File) null));
        assertNull(detector.detect(new java.io.File("/nonexistent/file.jpg")));
    }

    /* ════════════════════════════════════════════════════════
     *  10. QRMotionEvent 헬퍼 메서드
     * ════════════════════════════════════════════════════════ */

    @Test
    @DisplayName("QRMotionEvent.hasMotionType 정확도")
    void testHasMotionType() {
        QRDetectionResult prev = makeResult(200.0, 540.0, 0.0, 200.0, 0L);
        QRDetectionResult curr = makeResult(400.0, 540.0, 0.0, 200.0, 33L);

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);
        assertTrue(event.hasMotionType(MotionType.TRANSLATION));
        assertTrue(event.hasMotionType(MotionType.HORIZONTAL_RIGHT));
        assertFalse(event.hasMotionType(MotionType.ROTATION_CW));
        assertFalse(event.hasMotionType(MotionType.SCALE_UP));
    }

    @Test
    @DisplayName("QRMotionEvent.isStationary 정확도")
    void testIsStationary() {
        QRDetectionResult prev = makeResult(500.0, 400.0, 5.0, 200.0, 0L);
        QRDetectionResult curr = makeResult(500.0, 400.0, 5.0, 200.0, 33L);

        QRMotionEvent event = analyzer.analyze(prev, curr);
        assertNotNull(event);
        assertTrue(event.isStationary());
    }
}
