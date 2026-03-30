#!/usr/bin/env python3
"""
FHD QR 코드 테스트 이미지 생성기
=====================================
다양한 위치, 회전, 크기의 QR 코드가 포함된 1920×1080 PNG 이미지를 생성한다.

요구사항:
    pip install qrcode[pil] Pillow

사용법:
    python3 generate_test_images.py --output ./test-images --scenarios all
"""

import argparse
import math
import os
import sys

try:
    import qrcode
    from PIL import Image, ImageDraw, ImageFont
except ImportError:
    print("[ERROR] 필수 패키지 설치 필요:")
    print("  pip install qrcode[pil] Pillow")
    sys.exit(1)

# ── 상수 ──────────────────────────────────────────────────────────────
FHD_W, FHD_H = 1920, 1080
QR_DATA_DEFAULT = "https://example.com/qr-motion-test"
BACKGROUND_COLOR = (240, 240, 245)  # 밝은 배경
GRID_COLOR       = (200, 200, 210)  # 격자 색상
TEXT_COLOR       = (40, 40, 60)     # 정보 텍스트


def make_qr_image(data: str, box_size: int = 10, border: int = 4) -> Image.Image:
    """QR 코드 PIL 이미지를 생성한다."""
    qr = qrcode.QRCode(
        version=3,
        error_correction=qrcode.constants.ERROR_CORRECT_M,
        box_size=box_size,
        border=border,
    )
    qr.add_data(data)
    qr.make(fit=True)
    return qr.make_image(fill_color="black", back_color="white").convert("RGB")


def make_fhd_canvas(label: str = "") -> Image.Image:
    """FHD 배경 캔버스를 생성한다 (순수 흰 배경 - QR 감지 방해 없음)."""
    canvas = Image.new("RGB", (FHD_W, FHD_H), (255, 255, 255))
    draw = ImageDraw.Draw(canvas)
    # 레이블은 우상단에만 배치
    if label:
        draw.text((FHD_W - len(label)*7 - 10, 10), label, fill=TEXT_COLOR)
    return canvas


def paste_qr_rotated(canvas: Image.Image, qr_img: Image.Image,
                     center_x: int, center_y: int, angle_deg: float) -> Image.Image:
    """
    QR 이미지를 지정 각도로 회전하여 캔버스의 지정 중심 좌표에 붙여넣는다.
    
    회전 시 NEAREST 리샘플링을 사용하여 QR 패턴의 선명도를 유지한다.
    """
    if abs(angle_deg) < 0.1:
        # 회전 없이 단순 빤로 붙여넣기 (NEAREST, 선명도 보존)
        canvas_copy = canvas.copy()
        rx, ry = qr_img.size
        paste_x = center_x - rx // 2
        paste_y = center_y - ry // 2
        canvas_copy.paste(qr_img, (paste_x, paste_y))
        return canvas_copy
    
    # 회전이 있는 경우: 풍부한 캔버스에 회전 후 중앙 정렬로 잘라냄
    pad = int(max(qr_img.size) * 0.6)
    big_w = qr_img.width  + pad * 2
    big_h = qr_img.height + pad * 2
    big = Image.new("RGB", (big_w, big_h), (255, 255, 255))
    big.paste(qr_img, (pad, pad))
    # NEAREST 회전으로 QR 패턴 선명도 유지
    rotated = big.rotate(-angle_deg, resample=Image.NEAREST, expand=True)
    
    canvas_copy = canvas.copy()
    rx, ry = rotated.size
    paste_x = center_x - rx // 2
    paste_y = center_y - ry // 2
    canvas_copy.paste(rotated, (paste_x, paste_y))
    return canvas_copy


def add_info_text(img: Image.Image, info: dict) -> Image.Image:
    """이미지에 정보 텍스트를 추가한다 (우상단 영역)."""
    draw = ImageDraw.Draw(img)
    lines = [
        f"Scenario : {info.get('scenario', '?')}",
        f"Center   : ({info.get('cx', 0)}, {info.get('cy', 0)})",
        f"Rotation : {info.get('angle', 0):.1f}°",
        f"Size     : {info.get('size', 0)}px",
    ]
    # 텍스트를 우상단에 배치하여 QR 코드 가리지 않도로 함
    x_start = FHD_W - 420
    y_start = 10
    for i, line in enumerate(lines):
        draw.text((x_start, y_start + i * 22), line, fill=(40, 40, 60))
    return img


# ── 시나리오 생성 함수 ──────────────────────────────────────────────

def scenario_center(output_dir: str, qr_data: str):
    """시나리오 1: 화면 중앙, 정방향 (기준 프레임)"""
    canvas = make_fhd_canvas("Scenario: CENTER (reference)")
    qr = make_qr_image(qr_data, box_size=12)
    cx, cy, angle, size = FHD_W // 2, FHD_H // 2, 0.0, max(qr.size)
    result = paste_qr_rotated(canvas, qr, cx, cy, angle)
    result = add_info_text(result, dict(scenario="center", cx=cx, cy=cy, angle=angle, size=size))
    path = os.path.join(output_dir, "01_center.png")
    result.save(path)
    print(f"[OK] {path}")


def scenario_top_left(output_dir: str, qr_data: str):
    """시나리오 2: 좌상단 이동"""
    canvas = make_fhd_canvas("Scenario: TOP-LEFT")
    qr = make_qr_image(qr_data, box_size=12)
    cx, cy, angle, size = 350, 250, 0.0, max(qr.size)
    result = paste_qr_rotated(canvas, qr, cx, cy, angle)
    result = add_info_text(result, dict(scenario="top_left", cx=cx, cy=cy, angle=angle, size=size))
    path = os.path.join(output_dir, "02_top_left.png")
    result.save(path)
    print(f"[OK] {path}")


def scenario_bottom_right(output_dir: str, qr_data: str):
    """시나리오 3: 우하단 이동"""
    canvas = make_fhd_canvas("Scenario: BOTTOM-RIGHT")
    qr = make_qr_image(qr_data, box_size=12)
    cx, cy, angle, size = 1570, 830, 0.0, max(qr.size)
    result = paste_qr_rotated(canvas, qr, cx, cy, angle)
    result = add_info_text(result, dict(scenario="bottom_right", cx=cx, cy=cy, angle=angle, size=size))
    path = os.path.join(output_dir, "03_bottom_right.png")
    result.save(path)
    print(f"[OK] {path}")


def scenario_rotate_cw(output_dir: str, qr_data: str):
    """시나리오 4: 시계방향 30° 회전"""
    canvas = make_fhd_canvas("Scenario: ROTATE CW 30°")
    qr = make_qr_image(qr_data, box_size=12)
    cx, cy, angle, size = FHD_W // 2, FHD_H // 2, 30.0, max(qr.size)
    result = paste_qr_rotated(canvas, qr, cx, cy, angle)
    result = add_info_text(result, dict(scenario="rotate_cw30", cx=cx, cy=cy, angle=angle, size=size))
    path = os.path.join(output_dir, "04_rotate_cw30.png")
    result.save(path)
    print(f"[OK] {path}")


def scenario_rotate_ccw(output_dir: str, qr_data: str):
    """시나리오 5: 반시계방향 45° 회전"""
    canvas = make_fhd_canvas("Scenario: ROTATE CCW 45°")
    qr = make_qr_image(qr_data, box_size=12)
    cx, cy, angle, size = FHD_W // 2, FHD_H // 2, -45.0, max(qr.size)
    result = paste_qr_rotated(canvas, qr, cx, cy, angle)
    result = add_info_text(result, dict(scenario="rotate_ccw45", cx=cx, cy=cy, angle=angle, size=size))
    path = os.path.join(output_dir, "05_rotate_ccw45.png")
    result.save(path)
    print(f"[OK] {path}")


def scenario_rotate_180(output_dir: str, qr_data: str):
    """시나리오 6: 180° 회전 (상하 반전)"""
    canvas = make_fhd_canvas("Scenario: ROTATE 180°")
    qr = make_qr_image(qr_data, box_size=12)
    cx, cy, angle, size = FHD_W // 2, FHD_H // 2, 180.0, max(qr.size)
    result = paste_qr_rotated(canvas, qr, cx, cy, angle)
    result = add_info_text(result, dict(scenario="rotate_180", cx=cx, cy=cy, angle=angle, size=size))
    path = os.path.join(output_dir, "06_rotate_180.png")
    result.save(path)
    print(f"[OK] {path}")


def scenario_vertical_up(output_dir: str, qr_data: str):
    """시나리오 7: 수직 상향 이동 (화면 상단)"""
    canvas = make_fhd_canvas("Scenario: VERTICAL UP (y=150)")
    qr = make_qr_image(qr_data, box_size=12)
    cx, cy, angle, size = FHD_W // 2, 300, 0.0, max(qr.size)
    result = paste_qr_rotated(canvas, qr, cx, cy, angle)
    result = add_info_text(result, dict(scenario="vertical_up", cx=cx, cy=cy, angle=angle, size=size))
    path = os.path.join(output_dir, "07_vertical_up.png")
    result.save(path)
    print(f"[OK] {path}")


def scenario_vertical_down(output_dir: str, qr_data: str):
    """시나리오 8: 수직 하향 이동 (화면 하단)"""
    canvas = make_fhd_canvas("Scenario: VERTICAL DOWN (y=930)")
    qr = make_qr_image(qr_data, box_size=12)
    cx, cy, angle, size = FHD_W // 2, 780, 0.0, max(qr.size)
    result = paste_qr_rotated(canvas, qr, cx, cy, angle)
    result = add_info_text(result, dict(scenario="vertical_down", cx=cx, cy=cy, angle=angle, size=size))
    path = os.path.join(output_dir, "08_vertical_down.png")
    result.save(path)
    print(f"[OK] {path}")


def scenario_large_qr(output_dir: str, qr_data: str):
    """시나리오 9: 크게(확대) - 카메라 접근"""
    canvas = make_fhd_canvas("Scenario: LARGE QR (close-up)")
    qr = make_qr_image(qr_data, box_size=18)  # 큰 box_size
    cx, cy, angle, size = FHD_W // 2, FHD_H // 2, 0.0, max(qr.size)
    result = paste_qr_rotated(canvas, qr, cx, cy, angle)
    result = add_info_text(result, dict(scenario="large_qr", cx=cx, cy=cy, angle=angle, size=size))
    path = os.path.join(output_dir, "09_large_qr.png")
    result.save(path)
    print(f"[OK] {path}")


def scenario_small_qr(output_dir: str, qr_data: str):
    """시나리오 10: 작게(축소) - 카메라 이탈"""
    canvas = make_fhd_canvas("Scenario: SMALL QR (far away)")
    qr = make_qr_image(qr_data, box_size=3)   # 작은 box_size
    cx, cy, angle, size = FHD_W // 2, FHD_H // 2, 0.0, max(qr.size)
    result = paste_qr_rotated(canvas, qr, cx, cy, angle)
    result = add_info_text(result, dict(scenario="small_qr", cx=cx, cy=cy, angle=angle, size=size))
    path = os.path.join(output_dir, "10_small_qr.png")
    result.save(path)
    print(f"[OK] {path}")


def scenario_horizontal_sweep(output_dir: str, qr_data: str, steps: int = 6):
    """시나리오 11: 수평 좌→우 이동 시퀀스 (sequence 폴더)"""
    seq_dir = os.path.join(output_dir, "sequence_horizontal")
    os.makedirs(seq_dir, exist_ok=True)
    qr = make_qr_image(qr_data, box_size=12)
    size = max(qr.size)
    for i in range(steps):
        cx = int(400 + (FHD_W - 800) * i / (steps - 1))
        cy = FHD_H // 2
        canvas = make_fhd_canvas(f"H-Sweep {i+1}/{steps}  cx={cx}")
        result = paste_qr_rotated(canvas, qr, cx, cy, 0.0)
        result = add_info_text(result, dict(scenario=f"h_sweep_{i:02d}", cx=cx, cy=cy, angle=0.0, size=size))
        path = os.path.join(seq_dir, f"frame_{i:02d}.png")
        result.save(path)
    print(f"[OK] Horizontal sweep → {seq_dir} ({steps} frames)")


def scenario_vertical_sweep(output_dir: str, qr_data: str, steps: int = 6):
    """시나리오 12: 수직 상→하 이동 시퀀스"""
    seq_dir = os.path.join(output_dir, "sequence_vertical")
    os.makedirs(seq_dir, exist_ok=True)
    qr = make_qr_image(qr_data, box_size=12)
    size = max(qr.size)
    for i in range(steps):
        cy = int(300 + (FHD_H - 600) * i / (steps - 1))
        cx = FHD_W // 2
        canvas = make_fhd_canvas(f"V-Sweep {i+1}/{steps}  cy={cy}")
        result = paste_qr_rotated(canvas, qr, cx, cy, 0.0)
        result = add_info_text(result, dict(scenario=f"v_sweep_{i:02d}", cx=cx, cy=cy, angle=0.0, size=size))
        path = os.path.join(seq_dir, f"frame_{i:02d}.png")
        result.save(path)
    print(f"[OK] Vertical sweep → {seq_dir} ({steps} frames)")


def scenario_rotation_sweep(output_dir: str, qr_data: str, steps: int = 8):
    """시나리오 13: 회전 시퀀스 (0° → 360°)"""
    seq_dir = os.path.join(output_dir, "sequence_rotation")
    os.makedirs(seq_dir, exist_ok=True)
    qr = make_qr_image(qr_data, box_size=12)
    size = max(qr.size)
    for i in range(steps):
        angle = 360.0 * i / steps
        cx, cy = FHD_W // 2, FHD_H // 2
        canvas = make_fhd_canvas(f"Rotation {angle:.1f}°")
        result = paste_qr_rotated(canvas, qr, cx, cy, angle)
        result = add_info_text(result, dict(scenario=f"rot_{i:02d}", cx=cx, cy=cy, angle=angle, size=size))
        path = os.path.join(seq_dir, f"frame_{i:02d}.png")
        result.save(path)
    print(f"[OK] Rotation sweep → {seq_dir} ({steps} frames)")


def scenario_complex(output_dir: str, qr_data: str, steps: int = 8):
    """시나리오 14: 복합 이동+회전 시퀀스"""
    seq_dir = os.path.join(output_dir, "sequence_complex")
    os.makedirs(seq_dir, exist_ok=True)
    qr = make_qr_image(qr_data, box_size=12)
    size = max(qr.size)
    for i in range(steps):
        t = i / (steps - 1)
        cx = int(200 + 1500 * t)
        cy = int(FHD_H // 2 + 300 * math.sin(math.pi * t))
        angle = 45.0 * t
        canvas = make_fhd_canvas(f"Complex {i+1}/{steps}")
        result = paste_qr_rotated(canvas, qr, cx, cy, angle)
        result = add_info_text(result, dict(scenario=f"complex_{i:02d}", cx=cx, cy=cy, angle=angle, size=size))
        path = os.path.join(seq_dir, f"frame_{i:02d}.png")
        result.save(path)
    print(f"[OK] Complex sweep → {seq_dir} ({steps} frames)")


# ── 메인 ───────────────────────────────────────────────────────────

ALL_SCENARIOS = {
    "center":           scenario_center,
    "top_left":         scenario_top_left,
    "bottom_right":     scenario_bottom_right,
    "rotate_cw":        scenario_rotate_cw,
    "rotate_ccw":       scenario_rotate_ccw,
    "rotate_180":       scenario_rotate_180,
    "vertical_up":      scenario_vertical_up,
    "vertical_down":    scenario_vertical_down,
    "large_qr":         scenario_large_qr,
    "small_qr":         scenario_small_qr,
    "h_sweep":          scenario_horizontal_sweep,
    "v_sweep":          scenario_vertical_sweep,
    "rot_sweep":        scenario_rotation_sweep,
    "complex":          scenario_complex,
}


def main():
    parser = argparse.ArgumentParser(description="FHD QR 테스트 이미지 생성기")
    parser.add_argument("--output", default="./test-images",
                        help="출력 폴더 (기본: ./test-images)")
    parser.add_argument("--data", default=QR_DATA_DEFAULT,
                        help="QR 코드에 인코딩할 데이터")
    parser.add_argument("--scenarios", default="all",
                        help="생성할 시나리오 (쉼표 구분 또는 'all')")
    args = parser.parse_args()

    os.makedirs(args.output, exist_ok=True)

    if args.scenarios == "all":
        selected = list(ALL_SCENARIOS.keys())
    else:
        selected = [s.strip() for s in args.scenarios.split(",")]

    print(f"출력 폴더: {os.path.abspath(args.output)}")
    print(f"QR 데이터: {args.data}")
    print(f"시나리오: {selected}\n")

    for name in selected:
        fn = ALL_SCENARIOS.get(name)
        if fn is None:
            print(f"[WARN] 알 수 없는 시나리오: {name}")
            continue
        try:
            fn(args.output, args.data)
        except Exception as e:
            print(f"[ERROR] {name}: {e}")

    print(f"\n완료! 총 {len(selected)}개 시나리오 생성.")


if __name__ == "__main__":
    main()
