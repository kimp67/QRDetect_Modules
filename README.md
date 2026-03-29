# QR Motion Detector

FHD(1920×1080) 이미지에서 QR 코드를 인식하고, 연속 프레임 간의  
**회전 · 상하 움직임 · 화면 이동**을 감지하는 Java 모듈.

---

## 아키텍처

```
┌─────────────────────────────────────────────────────────────────┐
│                      QR Motion Detector                         │
│                                                                 │
│  FHD Image (1920×1080)                                          │
│       │                                                         │
│       ▼                                                         │
│  ┌────────────────┐    ┌──────────────────────────────────┐     │
│  │ QRCodeDetector │    │       감지 처리 흐름               │     │
│  │                │    │                                  │     │
│  │ 1. toRgb()     │    │  BufferedImage (INT_RGB 변환)     │     │
│  │ 2. prepareImage│───▶│  → ZXing QRCodeReader            │     │
│  │ 3. tryDecode() │    │  → ResultPoint (3~4점)           │     │
│  │ 4. rotRetry()  │    │  → 중심/각도/크기 계산            │     │
│  └────────────────┘    └──────────────────────────────────┘     │
│       │                                                         │
│       ▼  QRDetectionResult                                      │
│  ┌──────────────────┐                                           │
│  │ QRMotionAnalyzer │   연속 프레임 비교                        │
│  │                  │                                           │
│  │ deltaX / deltaY  │   ─ Translation (8방향)                   │
│  │ rotationDelta    │   ─ VERTICAL_UP / VERTICAL_DOWN          │
│  │ scaleRatio       │   ─ ROTATION_CW / ROTATION_CCW           │
│  └──────────────────┘   ─ SCALE_UP / SCALE_DOWN                │
│       │                                                         │
│       ▼  QRMotionEvent                                          │
│  ┌──────────────────────┐                                       │
│  │ QRDetectionPipeline  │  CLI / API 진입점                     │
│  │ QRVisualizationUtil  │  시각화 이미지 저장                    │
│  └──────────────────────┘                                       │
└─────────────────────────────────────────────────────────────────┘
```

---

## 모듈 구성

| 패키지 | 클래스 | 역할 |
|--------|--------|------|
| `detector` | `QRCodeDetector` | ZXing 기반 QR 인식, 각도·크기 계산 |
| `analyzer` | `QRMotionAnalyzer` | 프레임 간 움직임 분석 |
| `model` | `QRDetectionResult` | 단일 프레임 감지 결과 |
| `model` | `QRMotionEvent` | 프레임 간 움직임 이벤트 |
| `pipeline` | `QRDetectionPipeline` | 단일/시퀀스 처리, CLI 진입점 |
| `util` | `QRVisualizationUtil` | 결과 시각화 이미지 저장 |

---

## 감지 항목

### 위치 이동 (Translation)
8방향 이동 감지 — `UP`, `DOWN`, `LEFT`, `RIGHT`, `UP_LEFT`, `UP_RIGHT`, `DOWN_LEFT`, `DOWN_RIGHT`

```
MotionType.TRANSLATION
MotionType.VERTICAL_UP    / VERTICAL_DOWN
MotionType.HORIZONTAL_LEFT / HORIZONTAL_RIGHT
```

### 회전 (Rotation)
ZXing finder pattern 벡터(top-left → top-right)의 X축 기준 각도를 계산.

```
MotionType.ROTATION_CW   // 시계방향
MotionType.ROTATION_CCW  // 반시계방향
범위: (-180°, 180°]
```

### 크기 변화 (Scale)
QR 코드 크기 픽셀 비율로 카메라 접근/이탈 감지.

```
MotionType.SCALE_UP    // 크기 증가 (카메라 접근)
MotionType.SCALE_DOWN  // 크기 감소 (카메라 이탈)
```

---

## 빌드 환경

| 항목 | 버전 |
|------|------|
| Java | OpenJDK 11+ (1.8 소스 호환 가능) |
| Maven | 3.9.x |
| ZXing | 3.5.3 |
| Python | 3.11+ (테스트 이미지 생성용) |

---

## 빌드

```bash
# Maven 설치 확인
./apache-maven-3.9.6/bin/mvn -version

# 컴파일 + 테스트 + FAT JAR 생성
./apache-maven-3.9.6/bin/mvn package

# 테스트만 실행
./apache-maven-3.9.6/bin/mvn test
```

---

## CLI 사용법

```bash
# 단일 이미지 분석
java -jar target/qr-motion-detector.jar \
    --image /path/to/image.jpg \
    --output ./output \
    --visualize \
    --json

# 폴더 시퀀스 분석 (파일명 정렬 순)
java -jar target/qr-motion-detector.jar \
    --dir /path/to/frames/ \
    --output ./output \
    --visualize \
    --json

# 옵션
--image <path>          단일 이미지 파일 경로
--dir   <path>          이미지 폴더 경로
--output <path>         출력 폴더 (기본: ./output)
--move-threshold <n>    이동 감지 픽셀 임계값 (기본: 5.0)
--rot-threshold  <n>    회전 감지 각도 임계값 (기본: 2.0)
--visualize             감지 결과 시각화 이미지 저장
--json                  JSON 리포트 저장
```

---

## Java API 사용법

### 단일 이미지 감지

```java
import com.qrdetector.detector.QRCodeDetector;
import com.qrdetector.model.QRDetectionResult;

QRCodeDetector detector = new QRCodeDetector();
QRDetectionResult result = detector.detect(new File("image.jpg"));

if (result != null) {
    System.out.println("QR Data    : " + result.getQrData());
    System.out.println("Center     : (" + result.getCenterX() + ", " + result.getCenterY() + ")");
    System.out.println("Rotation   : " + result.getRotationAngleDeg() + "°");
    System.out.println("Size       : " + result.getEstimatedSizePx() + "px");
}
```

### 연속 프레임 움직임 분석

```java
import com.qrdetector.analyzer.QRMotionAnalyzer;
import com.qrdetector.model.QRMotionEvent;

QRMotionAnalyzer analyzer = new QRMotionAnalyzer(
    5.0,   // 이동 임계값 (픽셀)
    2.0,   // 회전 임계값 (도)
    0.05   // 크기 변화 임계값 (비율)
);

QRMotionEvent event = analyzer.analyze(prevResult, currResult);

System.out.println("이동: " + event.getPrimaryDirection());
System.out.println("회전: " + event.getRotationDirection());
System.out.println("deltaX: " + event.getDeltaX() + "px");
System.out.println("deltaY: " + event.getDeltaY() + "px");
System.out.println("회전량: " + event.getRotationDeltaDeg() + "°");
System.out.println("크기비: " + event.getScaleRatio());
```

### 시퀀스 일괄 처리

```java
import com.qrdetector.pipeline.QRDetectionPipeline;

QRDetectionPipeline pipeline = new QRDetectionPipeline(
    new QRCodeDetector(),
    new QRMotionAnalyzer(),
    true,               // 시각화 활성화
    true,               // JSON 리포트 활성화
    new File("output")  // 출력 폴더
);

// 단일 이미지
QRDetectionResult r = pipeline.analyzeSingle(new File("image.png"));

// 폴더 시퀀스 (파일명 정렬 순)
List<QRMotionEvent> events = pipeline.analyzeSequence(new File("frames/"));
```

---

## 테스트 이미지 생성 (Python)

```bash
pip install "qrcode[pil]" Pillow

# 전체 시나리오 생성
python3 scripts/generate_test_images.py \
    --output test-images \
    --data "YOUR_QR_DATA" \
    --scenarios all

# 특정 시나리오만
python3 scripts/generate_test_images.py \
    --scenarios center,rotate_cw,v_sweep,rot_sweep
```

### 시나리오 목록

| 시나리오 | 설명 |
|----------|------|
| `center` | 화면 중앙, 정방향 (기준) |
| `top_left` | 좌상단 이동 |
| `bottom_right` | 우하단 이동 |
| `rotate_cw` | 시계방향 30° 회전 |
| `rotate_ccw` | 반시계방향 45° 회전 |
| `rotate_180` | 180° 회전 |
| `vertical_up` | 화면 상단 이동 |
| `vertical_down` | 화면 하단 이동 |
| `large_qr` | 크게 (카메라 접근) |
| `small_qr` | 작게 (카메라 이탈) |
| `h_sweep` | 수평 이동 시퀀스 (6프레임) |
| `v_sweep` | 수직 이동 시퀀스 (6프레임) |
| `rot_sweep` | 회전 시퀀스 (8프레임, 0°→360°) |
| `complex` | 복합 이동+회전 시퀀스 (8프레임) |

---

## 출력 파일

```
output/
├── detection.json          # 단일 이미지 감지 결과
├── detections.json         # 시퀀스 전체 감지 결과
├── motion_events.json      # 프레임 간 움직임 이벤트
└── *_detected.png          # 시각화 이미지 (--visualize)
```

### motion_events.json 예시

```json
[
  {
    "deltaX": 224.0,
    "deltaY": 0.0,
    "totalMovePx": 224.0,
    "rotationDeltaDeg": 0.0,
    "scaleRatio": 1.0,
    "elapsedMs": 0,
    "primaryDirection": "RIGHT",
    "rotationDirection": "NONE",
    "motionTypes": ["TRANSLATION", "HORIZONTAL_RIGHT"]
  }
]
```

---

## 단위 테스트

```bash
./apache-maven-3.9.6/bin/mvn test
```

| 테스트 범주 | 수 |
|-------------|-----|
| 정지 상태 감지 | 2 |
| 8방향 이동 감지 | 8 |
| 수직 상하 이동 | 2 |
| 임계값 이하 미감지 | 2 |
| 회전 CW/CCW | 3 |
| 회전 래핑(±180°) | 1 |
| 크기 Scale Up/Down | 2 |
| 복합 움직임 | 1 |
| 시퀀스 분석 | 3 |
| null 안전성 | 3 |
| 파라미터 검증 | 2 |
| MotionEvent 헬퍼 | 2 |
| **합계** | **31** |

---

## 프로젝트 구조

```
qr-motion-detector/
├── pom.xml
├── src/
│   ├── main/
│   │   ├── java/com/qrdetector/
│   │   │   ├── detector/
│   │   │   │   └── QRCodeDetector.java       # QR 인식 엔진
│   │   │   ├── analyzer/
│   │   │   │   └── QRMotionAnalyzer.java     # 움직임 분석
│   │   │   ├── model/
│   │   │   │   ├── QRDetectionResult.java    # 감지 결과 모델
│   │   │   │   └── QRMotionEvent.java        # 움직임 이벤트 모델
│   │   │   ├── pipeline/
│   │   │   │   └── QRDetectionPipeline.java  # 메인 파이프라인/CLI
│   │   │   └── util/
│   │   │       └── QRVisualizationUtil.java  # 시각화 유틸리티
│   │   └── resources/
│   │       └── logback.xml
│   └── test/
│       └── java/com/qrdetector/
│           └── QRMotionDetectorTest.java     # 31개 단위 테스트
├── scripts/
│   └── generate_test_images.py              # FHD 테스트 이미지 생성
└── test-images/                             # 생성된 테스트 이미지
    ├── 01_center.png ~ 10_small_qr.png
    ├── sequence_horizontal/                 # 6프레임
    ├── sequence_vertical/                   # 6프레임
    ├── sequence_rotation/                   # 8프레임
    └── sequence_complex/                    # 8프레임
```
