package com.qrdetector.pipeline;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.qrdetector.analyzer.QRMotionAnalyzer;
import com.qrdetector.detector.QRCodeDetector;
import com.qrdetector.model.QRDetectionResult;
import com.qrdetector.model.QRMotionEvent;
import com.qrdetector.util.QRVisualizationUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * QR 코드 감지 + 움직임 분석 파이프라인.
 *
 * <h3>실행 모드</h3>
 * <pre>
 *  1) 단일 이미지 분석  : analyze(File)
 *  2) 폴더 시퀀스 분석  : analyzeSequence(File directory)
 *  3) CLI 실행          : main(String[] args)
 * </pre>
 *
 * <h3>CLI 사용법</h3>
 * <pre>
 *  # 단일 이미지
 *  java -jar qr-motion-detector.jar --image /path/to/image.jpg [--output output_dir]
 *
 *  # 폴더 시퀀스 (파일명 정렬 순)
 *  java -jar qr-motion-detector.jar --dir /path/to/frames/ [--output output_dir]
 *
 *  # 옵션
 *  --move-threshold  5.0   (이동 픽셀 임계값)
 *  --rot-threshold   2.0   (회전 도 임계값)
 *  --visualize             (결과 이미지 저장)
 *  --json                  (JSON 리포트 저장)
 * </pre>
 */
public class QRDetectionPipeline {

    private static final Logger log = LoggerFactory.getLogger(QRDetectionPipeline.class);

    /* ── 컴포넌트 ─────────────────────────────────────────────── */

    private final QRCodeDetector  detector;
    private final QRMotionAnalyzer analyzer;
    private final ObjectMapper     mapper;

    /* ── 파이프라인 옵션 ──────────────────────────────────────── */

    private final boolean enableVisualization;
    private final boolean enableJsonReport;
    private final File    outputDir;

    /* ── 생성자 ───────────────────────────────────────────────── */

    public QRDetectionPipeline() {
        this(new QRCodeDetector(), new QRMotionAnalyzer(),
             false, false, null);
    }

    public QRDetectionPipeline(QRCodeDetector detector,
                                QRMotionAnalyzer analyzer,
                                boolean enableVisualization,
                                boolean enableJsonReport,
                                File outputDir) {
        this.detector            = detector;
        this.analyzer            = analyzer;
        this.enableVisualization = enableVisualization;
        this.enableJsonReport    = enableJsonReport;
        this.outputDir           = outputDir;

        this.mapper = new ObjectMapper();
        this.mapper.enable(SerializationFeature.INDENT_OUTPUT);

        if (outputDir != null) {
            outputDir.mkdirs();
        }
    }

    /* ── 공개 API: 단일 이미지 ────────────────────────────────── */

    /**
     * 단일 이미지 파일을 분석한다.
     *
     * @param imageFile 입력 이미지 파일
     * @return 감지 결과 또는 null
     */
    public QRDetectionResult analyzeSingle(File imageFile) {
        log.info("Analyzing: {}", imageFile.getName());
        QRDetectionResult result = detector.detect(imageFile);

        if (result == null) {
            log.warn("No QR code found in: {}", imageFile.getName());
            return null;
        }

        log.info("QR detected: data='{}', angle={}°, center=({},{})",
                result.getQrData(),
                String.format("%.2f", result.getRotationAngleDeg()),
                String.format("%.0f", result.getCenterX()),
                String.format("%.0f", result.getCenterY()));

        // 시각화
        if (enableVisualization) {
            saveVisualization(imageFile, result);
        }

        return result;
    }

    /* ── 공개 API: 시퀀스 분석 ───────────────────────────────── */

    /**
     * 폴더 내 이미지 파일들을 정렬 순서로 분석하여
     * 연속 프레임 간의 움직임 이벤트를 반환한다.
     *
     * @param directory 이미지 파일이 있는 폴더
     * @return 움직임 이벤트 목록
     */
    public List<QRMotionEvent> analyzeSequence(File directory) {
        if (!directory.isDirectory()) {
            log.error("Not a directory: {}", directory);
            return Collections.emptyList();
        }

        // 이미지 파일 목록 수집 (파일명 정렬)
        File[] files = directory.listFiles(f ->
                f.isFile() && isImageFile(f.getName()));
        if (files == null || files.length == 0) {
            log.warn("No image files in: {}", directory);
            return Collections.emptyList();
        }
        Arrays.sort(files, Comparator.comparing(File::getName));

        log.info("Found {} image files in {}", files.length, directory.getName());

        // 각 이미지 감지
        List<QRDetectionResult> detections = new ArrayList<>();
        for (File f : files) {
            QRDetectionResult r = analyzeSingle(f);
            if (r != null) detections.add(r);
        }

        log.info("QR detected in {}/{} frames", detections.size(), files.length);

        // 움직임 분석
        List<QRMotionEvent> events = analyzer.analyzeSequence(detections);

        // 결과 출력
        printMotionSummary(events);

        // JSON 저장
        if (enableJsonReport && outputDir != null) {
            saveJsonReport(detections, events);
        }

        return events;
    }

    /* ── 내부 메서드: 저장 ────────────────────────────────────── */

    private void saveVisualization(File imageFile, QRDetectionResult result) {
        try {
            BufferedImage img = ImageIO.read(imageFile);
            String baseName = imageFile.getName()
                    .replaceAll("\\.[^.]+$", "") + "_detected.png";
            File outFile = (outputDir != null)
                    ? new File(outputDir, baseName)
                    : new File(imageFile.getParent(), baseName);

            QRVisualizationUtil.visualize(img, result, outFile);
        } catch (IOException e) {
            log.error("Visualization failed: {}", e.getMessage());
        }
    }

    private void saveJsonReport(List<QRDetectionResult> detections,
                                 List<QRMotionEvent> events) {
        try {
            // 감지 결과 JSON
            File detectFile = new File(outputDir, "detections.json");
            mapper.writeValue(detectFile, detections);
            log.info("Detection report: {}", detectFile.getAbsolutePath());

            // 움직임 이벤트 JSON
            File motionFile = new File(outputDir, "motion_events.json");
            // 간략화된 이벤트 직렬화
            List<Map<String, Object>> eventMaps = new ArrayList<>();
            for (QRMotionEvent e : events) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("deltaX",           round2(e.getDeltaX()));
                m.put("deltaY",           round2(e.getDeltaY()));
                m.put("totalMovePx",      round2(e.getTotalMovePx()));
                m.put("rotationDeltaDeg", round2(e.getRotationDeltaDeg()));
                m.put("scaleRatio",       round4(e.getScaleRatio()));
                m.put("elapsedMs",        e.getElapsedMs());
                m.put("primaryDirection", e.getPrimaryDirection().name());
                m.put("rotationDirection", e.getRotationDirection().name());
                List<String> types = new ArrayList<>();
                for (QRMotionEvent.MotionType t : e.getMotionTypes()) {
                    types.add(t.name());
                }
                m.put("motionTypes", types);
                eventMaps.add(m);
            }
            mapper.writeValue(motionFile, eventMaps);
            log.info("Motion report: {}", motionFile.getAbsolutePath());

        } catch (IOException e) {
            log.error("JSON report failed: {}", e.getMessage());
        }
    }

    /* ── 내부 메서드: 출력 ────────────────────────────────────── */

    private void printMotionSummary(List<QRMotionEvent> events) {
        System.out.println("\n" + "=".repeat(60));
        System.out.println("  QR Motion Detection Report");
        System.out.println("=".repeat(60));
        System.out.println(analyzer.summarizeEvents(events));

        if (!events.isEmpty()) {
            System.out.println("─".repeat(60));
            System.out.println("Frame-by-frame motion:");
            for (int i = 0; i < events.size(); i++) {
                QRMotionEvent e = events.get(i);
                System.out.printf("  [%03d→%03d] %s%n",
                        i, i + 1, e);
            }
        }
        System.out.println("=".repeat(60));
    }

    /* ── 유틸리티 ─────────────────────────────────────────────── */

    private boolean isImageFile(String name) {
        String lower = name.toLowerCase();
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".png") || lower.endsWith(".bmp")
                || lower.endsWith(".tiff") || lower.endsWith(".tif");
    }

    private double round2(double v) { return Math.round(v * 100.0) / 100.0; }
    private double round4(double v) { return Math.round(v * 10000.0) / 10000.0; }

    /* ── CLI 진입점 ───────────────────────────────────────────── */

    /**
     * CLI 진입점.
     *
     * <pre>
     *  --image &lt;path&gt;        단일 이미지 분석
     *  --dir   &lt;path&gt;        폴더 시퀀스 분석
     *  --output &lt;path&gt;       출력 폴더 (기본: ./output)
     *  --move-threshold &lt;n&gt;  이동 임계값 픽셀 (기본: 5.0)
     *  --rot-threshold  &lt;n&gt;  회전 임계값 도   (기본: 2.0)
     *  --visualize           시각화 이미지 저장
     *  --json                JSON 리포트 저장
     * </pre>
     */
    public static void main(String[] args) {
        // 기본값
        String imagePath = null;
        String dirPath   = null;
        String outputPath = "./output";
        double moveThr   = 5.0;
        double rotThr    = 2.0;
        boolean visualize = false;
        boolean json      = false;

        // 인수 파싱
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--image":          imagePath  = args[++i]; break;
                case "--dir":            dirPath    = args[++i]; break;
                case "--output":         outputPath = args[++i]; break;
                case "--move-threshold": moveThr    = Double.parseDouble(args[++i]); break;
                case "--rot-threshold":  rotThr     = Double.parseDouble(args[++i]); break;
                case "--visualize":      visualize  = true;      break;
                case "--json":           json       = true;      break;
                case "--help": case "-h":
                    printHelp();
                    return;
                default:
                    System.err.println("Unknown argument: " + args[i]);
            }
        }

        if (imagePath == null && dirPath == null) {
            System.err.println("Error: --image or --dir is required.");
            printHelp();
            System.exit(1);
        }

        // 파이프라인 초기화
        QRCodeDetector detector = new QRCodeDetector(moveThr, rotThr, true, 1.0, true);
        QRMotionAnalyzer analyzer = new QRMotionAnalyzer(moveThr, rotThr, 0.05);
        File outDir = new File(outputPath);

        QRDetectionPipeline pipeline = new QRDetectionPipeline(
                detector, analyzer, visualize, json, outDir);

        if (imagePath != null) {
            QRDetectionResult r = pipeline.analyzeSingle(new File(imagePath));
            if (r != null) {
                System.out.println(r);
                if (json && outDir != null) {
                    try {
                        File f = new File(outDir, "detection.json");
                        outDir.mkdirs();
                        pipeline.mapper.writeValue(f, r);
                        System.out.println("JSON saved: " + f.getAbsolutePath());
                    } catch (IOException e) {
                        log.error("JSON save error", e);
                    }
                }
            }
        } else {
            pipeline.analyzeSequence(new File(dirPath));
        }
    }

    private static void printHelp() {
        System.out.println("Usage:");
        System.out.println("  --image <path>          Analyze single image");
        System.out.println("  --dir   <path>          Analyze image sequence in directory");
        System.out.println("  --output <path>         Output directory (default: ./output)");
        System.out.println("  --move-threshold <n>    Movement threshold in pixels (default: 5.0)");
        System.out.println("  --rot-threshold  <n>    Rotation threshold in degrees (default: 2.0)");
        System.out.println("  --visualize             Save annotated images");
        System.out.println("  --json                  Save JSON report");
    }
}
