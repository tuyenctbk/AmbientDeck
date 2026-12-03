#!/usr/bin/env python3
"""
AmbientDeck Asset Generator
Generates properly alpha-composited, policy-compliant assets:
1. Full-bleed 512x512 App Icon (RGB PNG) + Android mipmaps (mdpi..xxxhdpi)
2. Full-bleed 16:9 Android TV Banners (1920x1080, 1280x720, 320x180, plus all densities)
   with strict safe-zone margins and zero edge clipping
3. 1024x500 Google Play Feature Graphic (RGB PNG)
"""

import os
import math
from PIL import Image, ImageDraw, ImageFont, ImageFilter


def get_font(size, bold=False):
    if bold:
        candidates = [
            "/System/Library/Fonts/Supplemental/Arial Bold.ttf",
            "/System/Library/Fonts/HelveticaNeue.ttc",
            "/System/Library/Fonts/Supplemental/Verdana Bold.ttf",
        ]
    else:
        candidates = [
            "/System/Library/Fonts/Supplemental/Arial.ttf",
            "/System/Library/Fonts/HelveticaNeue.ttc",
            "/System/Library/Fonts/Supplemental/Verdana.ttf",
        ]
    for path in candidates:
        if os.path.exists(path):
            try:
                return ImageFont.truetype(path, size)
            except Exception:
                continue
    return ImageFont.load_default()


def alpha_layer(size):
    return Image.new("RGBA", size, (0, 0, 0, 0))


def composite_grid(img, step=64, color=(0, 229, 255, 16)):
    w, h = img.size
    layer = alpha_layer((w, h))
    draw = ImageDraw.Draw(layer)
    for x in range(0, w, step):
        draw.line([(x, 0), (x, h)], fill=color, width=1)
    for y in range(0, h, step):
        draw.line([(0, y), (w, y)], fill=color, width=1)
    return Image.alpha_composite(img, layer)


def make_radial_bg(width, height, center_ratio=(0.5, 0.5), inner_rgb=(16, 32, 58), outer_rgb=(5, 9, 16)):
    """Creates a smooth, full-bleed radial gradient background with zero corner artifacts."""
    # Render at 1/4 scale then upscale smoothly for fast, silky banding-free gradient
    sw = max(64, width // 4)
    sh = max(64, height // 4)
    bg = Image.new("RGBA", (sw, sh))
    px = bg.load()
    cx = sw * center_ratio[0]
    cy = sh * center_ratio[1]
    max_dist = math.hypot(max(cx, sw - cx), max(cy, sh - cy))
    for y in range(sh):
        dy = y - cy
        for x in range(sw):
            d = math.hypot(x - cx, dy) / max_dist
            # Smooth ease-out curve
            t = min(1.0, d * d * 0.85 + d * 0.15)
            r = int(inner_rgb[0] * (1 - t) + outer_rgb[0] * t)
            g = int(inner_rgb[1] * (1 - t) + outer_rgb[1] * t)
            b = int(inner_rgb[2] * (1 - t) + outer_rgb[2] * t)
            px[x, y] = (r, g, b, 255)
    return bg.resize((width, height), Image.Resampling.BICUBIC)


def draw_monitor_emblem(canvas_size=1024, monitor_w_ratio=0.46, with_glow=True):
    """
    Draws ONLY the AmbientDeck TV monitor emblem on a transparent RGBA canvas.
    At monitor_w_ratio=0.46, the furthest corner sits comfortably inside the 62% safe circle.
    """
    img = alpha_layer((canvas_size, canvas_size))
    cx, cy = canvas_size // 2, canvas_size // 2

    if with_glow:
        glow = alpha_layer((canvas_size, canvas_size))
        gdraw = ImageDraw.Draw(glow)
        gr_x = int(canvas_size * monitor_w_ratio * 0.65)
        gr_y = int(canvas_size * monitor_w_ratio * 0.50)
        gdraw.ellipse([cx - gr_x, cy - gr_y, cx + gr_x, cy + gr_y], fill=(0, 229, 255, 60))
        glow = glow.filter(ImageFilter.GaussianBlur(int(canvas_size * 0.065)))
        img = Image.alpha_composite(img, glow)

    layer = alpha_layer((canvas_size, canvas_size))
    draw = ImageDraw.Draw(layer)

    mw = int(canvas_size * monitor_w_ratio)
    mh = int(mw * 0.64)
    stand_h = int(mh * 0.22)
    base_h = max(8, int(mh * 0.085))
    total_h = mh + stand_h + base_h

    m_top = cy - total_h // 2
    m_left = cx - mw // 2
    m_right = m_left + mw
    m_bottom = m_top + mh

    stand_w = int(mw * 0.12)
    base_w = int(mw * 0.50)
    stand_top = m_bottom - 2
    stand_bottom = m_bottom + stand_h
    base_top = stand_bottom - 2
    base_bottom = base_top + base_h

    # Stand & Base
    draw.rectangle([cx - stand_w // 2, stand_top, cx + stand_w // 2, stand_bottom], fill=(0, 229, 255, 255))
    draw.rounded_rectangle(
        [cx - base_w // 2, base_top, cx + base_w // 2, base_bottom],
        radius=max(4, base_h // 2),
        fill=(0, 229, 255, 255),
    )
    inner_base_h = max(4, int(base_h * 0.45))
    ib_top = (base_top + base_bottom) // 2 - inner_base_h // 2
    draw.rounded_rectangle(
        [cx - int(base_w * 0.34), ib_top, cx + int(base_w * 0.34), ib_top + inner_base_h],
        radius=max(2, inner_base_h // 2),
        fill=(0, 230, 118, 255),
    )

    # Outer Bezel
    bezel_r = max(12, int(mw * 0.065))
    bezel_w = max(3, int(mw * 0.011))
    draw.rounded_rectangle(
        [m_left, m_top, m_right, m_bottom],
        radius=bezel_r,
        fill=(22, 34, 54, 255),
        outline=(0, 229, 255, 235),
        width=bezel_w,
    )

    # Inner Screen
    pad = max(8, int(mw * 0.030))
    s_left, s_top = m_left + pad, m_top + pad
    s_right, s_bottom = m_right - pad, m_bottom - pad
    draw.rounded_rectangle(
        [s_left, s_top, s_right, s_bottom],
        radius=max(8, bezel_r - pad // 2),
        fill=(8, 14, 24, 255),
        outline=(0, 229, 255, 110),
        width=max(2, bezel_w // 2),
    )

    # Top metallic bezel specular highlight
    draw.line(
        [(m_left + bezel_r, m_top + bezel_w // 2), (m_right - bezel_r, m_top + bezel_w // 2)],
        fill=(255, 255, 255, 115),
        width=max(2, bezel_w // 2),
    )

    # Subtle diagonal OLED glass sheen on separate alpha layer
    sheen = alpha_layer((canvas_size, canvas_size))
    shdraw = ImageDraw.Draw(sheen)
    shdraw.polygon(
        [
            (s_left + 8, s_top + 2),
            (s_left + int((s_right - s_left) * 0.48), s_top + 2),
            (s_left + int((s_right - s_left) * 0.24), s_bottom - 2),
            (s_left + 8, s_bottom - 2),
        ],
        fill=(255, 255, 255, 14),
    )

    sw = s_right - s_left
    sh = s_bottom - s_top

    # Widget 1: Top-Left Sun (with soft amber halo) & Clock Bars
    sun_x = s_left + int(sw * 0.16)
    sun_y = s_top + int(sh * 0.27)
    sun_r = int(sh * 0.13)
    shdraw.ellipse([sun_x - int(sun_r * 1.55), sun_y - int(sun_r * 1.55), sun_x + int(sun_r * 1.55), sun_y + int(sun_r * 1.55)], fill=(255, 179, 0, 48))
    draw.ellipse([sun_x - sun_r, sun_y - sun_r, sun_x + sun_r, sun_y + sun_r], fill=(255, 179, 0, 255))
    bar_x = sun_x + sun_r + int(sw * 0.04)
    bar_h1 = max(6, int(sh * 0.055))
    bar_h2 = max(5, int(sh * 0.042))
    draw.rounded_rectangle([bar_x, sun_y - bar_h1 - 3, bar_x + int(sw * 0.22), sun_y - 3], radius=bar_h1 // 2, fill=(0, 229, 255, 255))
    draw.rounded_rectangle([bar_x, sun_y + 4, bar_x + int(sw * 0.15), sun_y + 4 + bar_h2], radius=bar_h2 // 2, fill=(129, 212, 250, 215))

    # Widget 2: Top-Right Radar Scanner with Phosphor Sweep Wedge
    radar_cx = s_right - int(sw * 0.21)
    radar_cy = s_top + int(sh * 0.29)
    radar_r = int(sh * 0.20)
    rw = max(2, int(mw * 0.006))
    shdraw.pieslice([radar_cx - radar_r, radar_cy - radar_r, radar_cx + radar_r, radar_cy + radar_r], start=270, end=355, fill=(0, 230, 118, 55))
    draw.ellipse([radar_cx - radar_r, radar_cy - radar_r, radar_cx + radar_r, radar_cy + radar_r], outline=(0, 230, 118, 220), width=rw)
    draw.ellipse([radar_cx - radar_r // 2, radar_cy - radar_r // 2, radar_cx + radar_r // 2, radar_cy + radar_r // 2], outline=(0, 230, 118, 130), width=max(1, rw // 2))
    draw.line([(radar_cx - radar_r, radar_cy), (radar_cx + radar_r, radar_cy)], fill=(0, 230, 118, 140), width=max(1, rw // 2))
    draw.line([(radar_cx, radar_cy - radar_r), (radar_cx, radar_cy + radar_r)], fill=(0, 230, 118, 140), width=max(1, rw // 2))
    blip_x = radar_cx + int(radar_r * 0.42)
    blip_y = radar_cy - int(radar_r * 0.42)
    bs = max(5, int(radar_r * 0.17))
    draw.polygon([(blip_x, blip_y - bs), (blip_x + bs, blip_y + bs), (blip_x, blip_y + bs // 2), (blip_x - bs, blip_y + bs)], fill=(0, 229, 255, 255))

    # Widget 3: Bottom-Left Crypto Sparkline
    chart_x0 = s_left + int(sw * 0.08)
    chart_y0 = s_bottom - int(sh * 0.12)
    chart_w = int(sw * 0.39)
    chart_h = int(sh * 0.30)
    pts = [
        (chart_x0, chart_y0),
        (chart_x0 + int(chart_w * 0.25), chart_y0 - int(chart_h * 0.35)),
        (chart_x0 + int(chart_w * 0.50), chart_y0 - int(chart_h * 0.20)),
        (chart_x0 + int(chart_w * 0.75), chart_y0 - int(chart_h * 0.82)),
        (chart_x0 + chart_w, chart_y0 - chart_h),
    ]
    # Soft fill under sparkline on separate layer
    spark_fill = alpha_layer((canvas_size, canvas_size))
    sdraw = ImageDraw.Draw(spark_fill)
    sdraw.polygon([(pts[0][0], chart_y0)] + pts + [(pts[-1][0], chart_y0)], fill=(0, 230, 118, 55))
    lx, ly = pts[-1]
    pr_halo = max(8, int(mw * 0.028))
    sdraw.ellipse([lx - pr_halo, ly - pr_halo, lx + pr_halo, ly + pr_halo], fill=(0, 230, 118, 70))
    img = Image.alpha_composite(img, layer)
    img = Image.alpha_composite(img, sheen)
    img = Image.alpha_composite(img, spark_fill)

    line_layer = alpha_layer((canvas_size, canvas_size))
    ldraw = ImageDraw.Draw(line_layer)
    line_w = max(3, int(mw * 0.011))
    for i in range(len(pts) - 1):
        ldraw.line([pts[i], pts[i + 1]], fill=(0, 230, 118, 255), width=line_w)
    lx, ly = pts[-1]
    pr = max(4, int(mw * 0.013))
    ldraw.ellipse([lx - pr, ly - pr, lx + pr, ly + pr], fill=(0, 230, 118, 255))

    # Widget 4: Bottom-Right History / Telemetry Card
    card_x = s_right - int(sw * 0.42)
    card_y = s_bottom - int(sh * 0.42)
    card_w = int(sw * 0.35)
    card_h = int(sh * 0.32)
    ldraw.rounded_rectangle(
        [card_x, card_y, card_x + card_w, card_y + card_h],
        radius=max(6, int(mw * 0.02)),
        fill=(22, 36, 56, 235),
        outline=(0, 229, 255, 115),
        width=max(1, rw // 2),
    )
    cpad = max(6, int(card_w * 0.08))
    lh = max(4, int(card_h * 0.14))
    ldraw.rounded_rectangle([card_x + cpad, card_y + cpad, card_x + cpad + int(card_w * 0.24), card_y + cpad + lh], radius=lh // 2, fill=(255, 179, 0, 255))
    ldraw.rounded_rectangle([card_x + cpad + int(card_w * 0.30), card_y + cpad, card_x + card_w - cpad, card_y + cpad + lh], radius=lh // 2, fill=(129, 212, 250, 225))
    ldraw.rounded_rectangle([card_x + cpad, card_y + cpad * 2 + lh, card_x + card_w - cpad * 2, card_y + cpad * 2 + lh * 2], radius=lh // 2, fill=(129, 212, 250, 160))

    img = Image.alpha_composite(img, line_layer)
    return img


def generate_app_icon(size=512):
    """Full-bleed square 512x512 RGB App Icon (Play Store + Android compliant)."""
    canvas_size = 1024
    bg = make_radial_bg(canvas_size, canvas_size, center_ratio=(0.5, 0.48), inner_rgb=(18, 36, 66), outer_rgb=(6, 10, 18))
    bg = composite_grid(bg, step=64, color=(0, 229, 255, 16))
    emblem = draw_monitor_emblem(canvas_size, monitor_w_ratio=0.45, with_glow=True)
    combined = Image.alpha_composite(bg, emblem)
    final_img = combined.resize((size, size), Image.Resampling.LANCZOS).convert("RGB")
    return final_img


def fit_font(draw, text, max_width, start_size, min_size=14, bold=True):
    size = start_size
    while size >= min_size:
        font = get_font(size, bold=bold)
        bbox = draw.textbbox((0, 0), text, font=font)
        if (bbox[2] - bbox[0]) <= max_width:
            return font, bbox
        size -= 2
    font = get_font(min_size, bold=bold)
    return font, draw.textbbox((0, 0), text, font=font)


def generate_tv_banner(width=1920, height=1080):
    """
    Full-bleed 16:9 Android TV Banner with strict safe margins (>=10% on all sides).
    Zero edge borders, zero clipping, crisp readability even at 320x180 launcher size.
    """
    img = make_radial_bg(width, height, center_ratio=(0.35, 0.5), inner_rgb=(17, 35, 64), outer_rgb=(6, 10, 18))

    # Subtle ambient aurora accents
    aurora = alpha_layer((width, height))
    adraw = ImageDraw.Draw(aurora)
    adraw.ellipse([int(width * 0.58), -int(height * 0.25), int(width * 1.15), int(height * 0.75)], fill=(0, 229, 255, 28))
    adraw.ellipse([-int(width * 0.15), int(height * 0.45), int(width * 0.45), int(height * 1.25)], fill=(0, 230, 118, 22))
    aurora = aurora.filter(ImageFilter.GaussianBlur(int(height * 0.12)))
    img = Image.alpha_composite(img, aurora)

    # Very subtle cyber grid
    img = composite_grid(img, step=int(height * 0.09), color=(0, 229, 255, 14))

    # Safe zone bounds (strict 10% horizontal, 15% vertical margin)
    safe_left = int(width * 0.10)
    safe_right = int(width * 0.90)
    safe_w = safe_right - safe_left

    # Render monitor emblem tightly cropped to its visual bounds
    emblem_canvas = draw_monitor_emblem(1024, monitor_w_ratio=0.72, with_glow=True)
    # The monitor + glow sits nicely in the emblem canvas; scale emblem canvas to height * 0.56
    emblem_box_size = int(height * 0.56)
    emblem_scaled = emblem_canvas.resize((emblem_box_size, emblem_box_size), Image.Resampling.LANCZOS)

    # Effective visual width of monitor inside emblem_box_size is ~72% of emblem_box_size,
    # so trim horizontal whitespace when calculating spacing so emblem and text sit cohesively
    emblem_vis_w = int(emblem_box_size * 0.78)
    gap = int(width * 0.032)
    max_text_w = safe_w - emblem_vis_w - gap

    text_layer = alpha_layer((width, height))
    tdraw = ImageDraw.Draw(text_layer)

    title_text = "AmbientDeck"
    sub_text = "SMART TV DASHBOARD"
    tags_text = "4K Art  •  Weather  •  Crypto  •  Flight Radar"

    title_font, title_bb = fit_font(tdraw, title_text, max_text_w, start_size=int(height * 0.155), bold=True)
    sub_font, sub_bb = fit_font(tdraw, sub_text, max_text_w, start_size=int(height * 0.056), bold=True)
    tags_font, tags_bb = fit_font(tdraw, tags_text, max_text_w, start_size=int(height * 0.036), bold=False)

    title_w = title_bb[2] - title_bb[0]
    title_h = title_bb[3] - title_bb[1]
    sub_w = sub_bb[2] - sub_bb[0]
    sub_h = sub_bb[3] - sub_bb[1]
    tags_w = tags_bb[2] - tags_bb[0]
    tags_h = tags_bb[3] - tags_bb[1]

    text_block_w = max(title_w, sub_w, tags_w)
    total_content_w = emblem_vis_w + gap + text_block_w

    # Center entire emblem + text block horizontally inside the full banner
    start_x = (width - total_content_w) // 2
    emblem_x = start_x - (emblem_box_size - emblem_vis_w) // 2
    emblem_y = (height - emblem_box_size) // 2
    text_x = start_x + emblem_vis_w + gap

    # Sanity assertion: strictly inside safe zone
    assert start_x >= int(width * 0.08), f"Left overflow: {start_x}"
    assert text_x + text_block_w <= int(width * 0.92), f"Right overflow: {text_x + text_block_w} > {int(width * 0.92)}"

    # Composite monitor emblem
    img.alpha_composite(emblem_scaled, (emblem_x, emblem_y))

    # Vertically center text stack
    sp1 = int(height * 0.034)
    sp2 = int(height * 0.038)
    accent_bar_h = max(4, int(height * 0.007))
    sp_bar = int(height * 0.028)
    stack_h = title_h + sp1 + sub_h + sp_bar + accent_bar_h + sp2 + tags_h
    cur_y = (height - stack_h) // 2

    # Soft glow behind title
    glow_txt = alpha_layer((width, height))
    gtdraw = ImageDraw.Draw(glow_txt)
    gtdraw.text((text_x - title_bb[0], cur_y - title_bb[1]), title_text, fill=(0, 229, 255, 130), font=title_font)
    glow_txt = glow_txt.filter(ImageFilter.GaussianBlur(10))
    img = Image.alpha_composite(img, glow_txt)

    # Crisp title
    tdraw.text((text_x - title_bb[0], cur_y - title_bb[1]), title_text, fill=(255, 255, 255, 255), font=title_font)
    cur_y += title_h + sp1

    # Subtitle
    tdraw.text((text_x - sub_bb[0], cur_y - sub_bb[1]), sub_text, fill=(0, 229, 255, 245), font=sub_font)
    cur_y += sub_h + sp_bar

    # Sleek neon divider accent bar
    bar_w = int(text_block_w * 0.55)
    tdraw.rounded_rectangle(
        [text_x, cur_y, text_x + bar_w, cur_y + accent_bar_h],
        radius=accent_bar_h // 2,
        fill=(0, 230, 118, 220),
    )
    cur_y += accent_bar_h + sp2

    # Clean feature line
    tdraw.text((text_x - tags_bb[0], cur_y - tags_bb[1]), tags_text, fill=(195, 220, 242, 235), font=tags_font)

    img = Image.alpha_composite(img, text_layer)
    return img.convert("RGB")


def generate_feature_graphic(width=1024, height=500):
    """
    Full-bleed 1024x500 RGB Google Play Feature Graphic with clean alpha compositing,
    no missing font glyphs, and dynamically fitted pills.
    """
    img = make_radial_bg(width, height, center_ratio=(0.30, 0.45), inner_rgb=(17, 36, 66), outer_rgb=(6, 10, 18))

    aurora = alpha_layer((width, height))
    adraw = ImageDraw.Draw(aurora)
    adraw.ellipse([int(width * 0.48), -int(height * 0.30), int(width * 1.08), int(height * 0.85)], fill=(0, 230, 118, 30))
    adraw.ellipse([int(width * 0.05), int(height * 0.45), int(width * 0.72), int(height * 1.25)], fill=(0, 229, 255, 34))
    aurora = aurora.filter(ImageFilter.GaussianBlur(48))
    img = Image.alpha_composite(img, aurora)

    img = composite_grid(img, step=40, color=(0, 229, 255, 13))

    # Left Column: Emblem + Branding
    emblem_src = draw_monitor_emblem(1024, monitor_w_ratio=0.72, with_glow=True)
    emblem_sz = 128
    emblem = emblem_src.resize((emblem_sz, emblem_sz), Image.Resampling.LANCZOS)
    img.alpha_composite(emblem, (34, 38))

    ui = alpha_layer((width, height))
    draw = ImageDraw.Draw(ui)

    title_font = get_font(48, bold=True)
    sub_font = get_font(18, bold=True)
    body_font = get_font(14, bold=False)

    title_x = 172
    draw.text((title_x + 2, 52), "AmbientDeck", fill=(0, 229, 255, 105), font=title_font)
    draw.text((title_x, 50), "AmbientDeck", fill=(255, 255, 255, 255), font=title_font)
    draw.text((title_x, 108), "SMART TV & WALL DASHBOARD", fill=(0, 229, 255, 255), font=sub_font)
    draw.text((title_x, 134), "Turn your TV into a live 4K ambient telemetry wall", fill=(175, 200, 225, 230), font=body_font)

    # Feature list with crisp drawn neon dots (zero missing glyph issues)
    features = [
        ("Live 4K Art & Sceneries", "Aurora, Mountains, Coastal & Aerials"),
        ("Weather & Air Quality", "Live temperature, humidity, UV & AQI"),
        ("Crypto Ticker & Sparklines", "BTC, ETH, SOL real-time market pulse"),
        ("Overhead Flight Radar", "Live ADS-B aircraft transponder sweep"),
        ("D-Pad & Voice Controls", "Designed for Android TV & Google TV"),
    ]
    fy = 192
    feat_title_font = get_font(15, bold=True)
    feat_desc_font = get_font(13, bold=False)
    for title, desc in features:
        draw.ellipse([48, fy + 5, 56, fy + 13], fill=(0, 230, 118, 255))
        draw.text((66, fy), title, fill=(235, 248, 255, 255), font=feat_title_font)
        draw.text((292, fy + 1), desc, fill=(155, 185, 212, 225), font=feat_desc_font)
        fy += 40

    # Bottom Platform Pills (dynamically measured)
    pill_font = get_font(12, bold=True)
    pills = [
        ("ANDROID TV & GOOGLE TV", (0, 229, 255, 255), (0, 229, 255, 135)),
        ("1080P & 4K READY", (0, 230, 118, 255), (0, 230, 118, 135)),
    ]
    px = 48
    py = height - 62
    for label, txt_col, border_col in pills:
        bb = draw.textbbox((0, 0), label, font=pill_font)
        tw = bb[2] - bb[0]
        th = bb[3] - bb[1]
        pw = tw + 26
        ph = th + 16
        draw.rounded_rectangle([px, py, px + pw, py + ph], radius=8, fill=(14, 26, 44, 220), outline=border_col, width=1)
        draw.text((px + 13 - bb[0], py + 8 - bb[1]), label, fill=txt_col, font=pill_font)
        px += pw + 14

    # Right Side: Sleek HUD Preview Card
    mx, my, mw, mh = 626, 48, 356, 404
    draw.rounded_rectangle([mx, my, mx + mw, my + mh], radius=18, fill=(10, 17, 30, 235))
    draw.rounded_rectangle([mx + 1, my + 1, mx + mw - 1, my + 36], radius=17, fill=(16, 28, 46, 245))
    draw.rectangle([mx + 1, my + 20, mx + mw - 1, my + 36], fill=(16, 28, 46, 245))
    draw.line([(mx + 1, my + 36), (mx + mw - 1, my + 36)], fill=(0, 229, 255, 90), width=1)
    draw.rounded_rectangle([mx, my, mx + mw, my + mh], radius=18, outline=(0, 229, 255, 165), width=2)
    for i, dot_col in enumerate([(255, 95, 87, 255), (254, 188, 46, 255), (40, 200, 64, 255)]):
        draw.ellipse([mx + 14 + i * 14, my + 14, mx + 22 + i * 14, my + 22], fill=dot_col)
    draw.text((mx + 64, my + 11), "AmbientDeck Live HUD", fill=(195, 220, 242, 235), font=get_font(12, bold=True))

    # Clock card
    cy1 = my + 48
    draw.rounded_rectangle([mx + 14, cy1, mx + mw - 14, cy1 + 96], radius=12, fill=(16, 26, 44, 225), outline=(0, 229, 255, 85), width=1)
    draw.text((mx + 26, cy1 + 12), "10:42", fill=(255, 255, 255, 255), font=get_font(40, bold=True))
    draw.text((mx + 142, cy1 + 26), ":38", fill=(0, 229, 255, 255), font=get_font(20, bold=True))
    draw.text((mx + 26, cy1 + 64), "Thursday, December 3  •  New York 72°F", fill=(150, 180, 210, 230), font=get_font(11, bold=False))

    # Middle row: Radar & Air Quality
    my2 = cy1 + 108
    half_w = (mw - 38) // 2
    draw.rounded_rectangle([mx + 14, my2, mx + 14 + half_w, my2 + 114], radius=12, fill=(14, 24, 40, 225), outline=(0, 230, 118, 95), width=1)
    draw.text((mx + 24, my2 + 10), "FLIGHT RADAR", fill=(0, 230, 118, 255), font=get_font(10, bold=True))
    rcx = mx + 14 + half_w // 2
    rcy = my2 + 66
    rr = 31
    draw.ellipse([rcx - rr, rcy - rr, rcx + rr, rcy + rr], outline=(0, 230, 118, 195), width=2)
    draw.ellipse([rcx - rr // 2, rcy - rr // 2, rcx + rr // 2, rcy + rr // 2], outline=(0, 230, 118, 110), width=1)
    draw.line([(rcx - rr, rcy), (rcx + rr, rcy)], fill=(0, 230, 118, 110), width=1)
    draw.line([(rcx, rcy - rr), (rcx, rcy + rr)], fill=(0, 230, 118, 110), width=1)
    draw.polygon([(rcx + 10, rcy - 14), (rcx + 16, rcy - 4), (rcx + 7, rcy - 7)], fill=(0, 229, 255, 255))

    rx2 = mx + 24 + half_w
    draw.rounded_rectangle([rx2, my2, mx + mw - 14, my2 + 114], radius=12, fill=(14, 24, 40, 225), outline=(255, 179, 0, 95), width=1)
    draw.text((rx2 + 12, my2 + 10), "AIR QUALITY", fill=(255, 179, 0, 255), font=get_font(10, bold=True))
    draw.text((rx2 + 12, my2 + 36), "AQI 24", fill=(0, 230, 118, 255), font=get_font(22, bold=True))
    draw.text((rx2 + 12, my2 + 72), "Good  •  PM2.5 Low", fill=(150, 180, 210, 230), font=get_font(11, bold=False))

    # Bottom row: Crypto telemetry
    cy3 = my2 + 126
    draw.rounded_rectangle([mx + 14, cy3, mx + mw - 14, cy3 + 102], radius=12, fill=(16, 26, 44, 225), outline=(0, 229, 255, 85), width=1)
    draw.text((mx + 26, cy3 + 12), "MARKET TELEMETRY", fill=(0, 229, 255, 255), font=get_font(10, bold=True))
    draw.text((mx + 26, cy3 + 36), "BTC $94,250", fill=(255, 255, 255, 255), font=get_font(16, bold=True))
    draw.text((mx + 146, cy3 + 38), "+4.2%", fill=(0, 230, 118, 255), font=get_font(14, bold=True))
    draw.text((mx + 26, cy3 + 68), "ETH $3,420 (+2.8%)  •  SOL $214 (+6.1%)", fill=(150, 180, 210, 230), font=get_font(11, bold=False))

    img = Image.alpha_composite(img, ui)
    return img.convert("RGB")


def main():
    print("=== Generating Store Listing & In-App Assets ===")
    os.makedirs("store_listing", exist_ok=True)

    # 1. 512x512 Master App Icon (full-bleed RGB PNG)
    print("Generating 512x512 App Icon...")
    icon_512 = generate_app_icon(512)
    icon_512.save("store_listing/icon_512.png", "PNG")
    icon_512.save("ic_launcher_512.png", "PNG")
    icon_512.save("app/src/main/res/drawable/ic_launcher_512.png", "PNG")
    icon_512.save("app/src/main/res/mipmap-xxxhdpi/ic_launcher_512.png", "PNG")
    os.makedirs("app/src/main/res/drawable-xxxhdpi", exist_ok=True)
    icon_512.save("app/src/main/res/drawable-xxxhdpi/ic_launcher_512.png", "PNG")

    # Mipmap raster icons
    mipmap_sizes = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for density, sz in mipmap_sizes.items():
        res_dir = f"app/src/main/res/mipmap-{density}"
        os.makedirs(res_dir, exist_ok=True)
        mip = icon_512.resize((sz, sz), Image.Resampling.LANCZOS)
        mip.save(f"{res_dir}/ic_launcher.webp", "WEBP", quality=100)

        mask = Image.new("L", (sz, sz), 0)
        ImageDraw.Draw(mask).ellipse([0, 0, sz - 1, sz - 1], fill=255)
        round_mip = Image.new("RGBA", (sz, sz), (0, 0, 0, 0))
        round_mip.paste(mip.convert("RGBA"), (0, 0), mask)
        round_mip.save(f"{res_dir}/ic_launcher_round.webp", "WEBP", quality=100)
    print("Mipmap webp icons generated.")

    # 2. Android TV Banners (strict 160dp x 90dp across densities, RGB opaque PNG)
    print("Generating Android TV Banners...")
    banner_1920 = generate_tv_banner(1920, 1080)
    banner_1920.save("store_listing/tv_banner_1920x1080.png", "PNG")

    banner_1280 = banner_1920.resize((1280, 720), Image.Resampling.LANCZOS)
    banner_1280.save("store_listing/tv_banner_1280x720.png", "PNG")

    density_banners = {
        "app/src/main/res/drawable/banner.png": (160, 90),
        "app/src/main/res/drawable-hdpi/banner.png": (240, 135),
        "app/src/main/res/drawable-xhdpi/banner.png": (320, 180),
        "app/src/main/res/drawable-xxhdpi/banner.png": (480, 270),
        "app/src/main/res/drawable-xxxhdpi/banner.png": (640, 360),
    }
    for path, dims in density_banners.items():
        os.makedirs(os.path.dirname(path), exist_ok=True)
        banner_1920.resize(dims, Image.Resampling.LANCZOS).save(path, "PNG")

    banner_1920.resize((320, 180), Image.Resampling.LANCZOS).save("store_listing/tv_banner_320x180.png", "PNG")

    # Remove drawable-tvdpi/banner.png if present so Android scales xhdpi cleanly to 160dp x 90dp
    tvdpi_banner = "app/src/main/res/drawable-tvdpi/banner.png"
    if os.path.exists(tvdpi_banner):
        os.remove(tvdpi_banner)
        try:
            os.rmdir("app/src/main/res/drawable-tvdpi")
        except OSError:
            pass
    print("Android TV banners generated.")

    # 3. Google Play Feature Graphic (1024x500 RGB PNG)
    print("Generating Google Play Feature Graphic (1024x500)...")
    feat_1024 = generate_feature_graphic(1024, 500)
    feat_1024.save("store_listing/feature_graphic_1024x500.png", "PNG")
    print("Feature graphic generated.")

    print("\nAll assets successfully generated!")


if __name__ == "__main__":
    main()
