"""Reconstruct an explicitly exported local AR trace. RF masks are not ground truth."""
import argparse
import base64
import io
import json
import math
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter


def decode_png(value):
    return Image.open(io.BytesIO(base64.b64decode(value.split(',', 1)[1]))).convert('RGBA')


def transform(matrix, point):
    x, y, z = point
    w = matrix[3]*x + matrix[7]*y + matrix[11]*z + matrix[15]
    if abs(w) < 1e-12:
        raise ValueError('Degenerate matrix')
    return tuple((matrix[row]*x + matrix[4+row]*y + matrix[8+row]*z + matrix[12+row])/w for row in range(3))


def raster(meshes, matrix, frame, alpha=None, size=256):
    """Pixel-center triangle raster, nearest alpha; geometric union ignores culling/depth."""
    width, height = frame
    image = Image.new('L', frame)
    pixels = image.load()
    for mesh in meshes:
        positions = mesh['positions']
        vertices = []
        for index in range(0, len(positions), 3):
            world = transform(matrix, transform(mesh['matrix'], positions[index:index+3]))
            vertices.append((world[0]*width, (1-world[1])*height))
        uv = mesh['uv1']
        indices = mesh['indices']
        for offset in range(0, len(indices), 3):
            ids = indices[offset:offset+3]
            a, b, c = [vertices[i] for i in ids]
            divisor = (b[1]-c[1])*(a[0]-c[0]) + (c[0]-b[0])*(a[1]-c[1])
            if abs(divisor) < 1e-10:
                continue
            left = max(0, math.floor(min(p[0] for p in (a, b, c))))
            right = min(width-1, math.ceil(max(p[0] for p in (a, b, c))))
            top = max(0, math.floor(min(p[1] for p in (a, b, c))))
            bottom = min(height-1, math.ceil(max(p[1] for p in (a, b, c))))
            for y in range(top, bottom+1):
                for x in range(left, right+1):
                    px, py = x+.5, y+.5
                    u = ((b[1]-c[1])*(px-c[0])+(c[0]-b[0])*(py-c[1]))/divisor
                    v = ((c[1]-a[1])*(px-c[0])+(a[0]-c[0])*(py-c[1]))/divisor
                    w = 1-u-v
                    if min(u, v, w) < -1e-8:
                        continue
                    if alpha is not None:
                        tex_u = u*uv[ids[0]*2] + v*uv[ids[1]*2] + w*uv[ids[2]*2]
                        tex_v = u*uv[ids[0]*2+1] + v*uv[ids[1]*2+1] + w*uv[ids[2]*2+1]
                        tx = min(size-1, max(0, math.floor(tex_u*size)))
                        ty = min(size-1, max(0, math.floor((1-tex_v)*size)))
                        if not alpha[ty*size+tx]:
                            continue
                    pixels[x, y] = 255
    return image


def raw_mask(nail, frame):
    image = Image.new('L', frame)
    pixels = image.load()
    crop, size = nail['crop'], nail['size']
    for y in range(max(0, math.floor(crop['y'])), min(frame[1], math.ceil(crop['y']+crop['height']))):
        for x in range(max(0, math.floor(crop['x'])), min(frame[0], math.ceil(crop['x']+crop['width']))):
            sx = math.floor((x+.5-crop['x'])/crop['width']*size)
            sy = math.floor((y+.5-crop['y'])/crop['height']*size)
            if 0 <= sx < size and 0 <= sy < size and nail['mask'][sy*size+sx]:
                pixels[x, y] = 255
    return image


def area(image):
    return image.histogram()[255]


def recall(reference, prediction):
    count = area(reference)
    return area(ImageChops.multiply(reference, prediction))/count if count else None


def iou(a, b):
    union = area(ImageChops.lighter(a, b))
    return area(ImageChops.multiply(a, b))/union if union else None


def outline(background, mask, color):
    edge = ImageChops.subtract(mask.filter(ImageFilter.MaxFilter(3)), mask.filter(ImageFilter.MinFilter(3)))
    output = background.convert('RGB').copy()
    output.paste(color, mask=edge)
    return output


def analyse(trace, destination):
    destination.mkdir(parents=True, exist_ok=True)
    capture, display = trace['capture'], trace['display']
    frame = (capture['frame']['width'], capture['frame']['height'])
    capture_image, display_image, overlay = [decode_png(value) for value in (capture['imagePng'], display['imagePng'], display['overlayPng'])]
    if capture_image.size != frame or display_image.size != frame:
        raise ValueError('Image dimensions do not match paired frame metadata')
    capture_image.save(destination/'capture.png')
    display_image.save(destination/'display.png')
    overlay.save(destination/'overlay.png')
    size, alpha = trace['alpha']['size'], trace['alpha']['mask']
    alpha_image = Image.frombytes('L', (size, size), bytes(255*value for value in alpha))
    alpha_image.save(destination/'aligned-alpha.png')
    identity = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]
    aspect = trace['aspect']
    plane = [{'positions': [-.5, -aspect/2, 0, .5, -aspect/2, 0, -.5, aspect/2, 0, .5, aspect/2, 0],
              'uv1': [0, 0, 1, 0, 0, 1, 1, 1], 'indices': [0, 1, 2, 2, 1, 3], 'matrix': identity}]
    surfaces = [mesh for mesh in trace['meshes'] if mesh['name'] == 'NailSurface']
    if not surfaces:
        raise ValueError('No named surface in actual model')
    raw = raw_mask(trace['localization'], frame)
    alpha_plane = raster(plane, capture['matrix'], frame, alpha, size)
    geometry = raster(surfaces, capture['matrix'], frame)
    mesh_alpha = raster(surfaces, capture['matrix'], frame, alpha, size)
    expected_display = raster(surfaces, display['unfilteredMatrix'], frame, alpha, size)
    filtered_display = raster(surfaces, display['matrix'], frame, alpha, size)
    actual = overlay.getchannel('A').resize(frame, Image.Resampling.BILINEAR).point(lambda value: 255 if value >= 128 else 0)
    uv_footprint = Image.new('L', (size, size))
    uv_draw = ImageDraw.Draw(uv_footprint)
    for mesh in surfaces:
        uv, indices = mesh['uv1'], mesh['indices']
        for offset in range(0, len(indices), 3):
            uv_draw.polygon([(uv[i*2]*size-.5, (1-uv[i*2+1])*size-.5) for i in indices[offset:offset+3]], fill=255)
    uv_loss = ImageChops.subtract(alpha_image, uv_footprint)
    uv_footprint.save(destination/'uv-geometry-footprint.png')
    uv_loss.save(destination/'uv-missing-alpha.png')
    for name, image in [('rf-mask', raw), ('alpha-plane', alpha_plane), ('geometry', geometry), ('mesh-alpha', mesh_alpha), ('expected-display', expected_display), ('filtered-display', filtered_display), ('actual-overlay-alpha', actual)]:
        image.save(destination/(name+'.png'))
    union_box = ImageChops.lighter(ImageChops.lighter(raw, alpha_plane), mesh_alpha).getbbox()
    if union_box is None:
        raise ValueError('Empty diagnostic target')
    left, top, right, bottom = union_box
    crop = (max(0, left-16), max(0, top-16), min(frame[0], right+16), min(frame[1], bottom+16))
    stages = [('RF prediction', raw, (0, 255, 0)), ('Aligned alpha / plane', alpha_plane, (255, 160, 0)), ('Actual surface + alpha', mesh_alpha, (0, 220, 255)), ('RF missing after mesh', ImageChops.subtract(raw, mesh_alpha), (255, 0, 0))]
    sheet = Image.new('RGB', (4*320, 360), '#eeeeee')
    draw = ImageDraw.Draw(sheet)
    for index, (name, mask, color) in enumerate(stages):
        tile = outline(capture_image, mask, color).crop(crop)
        scale = min(316/tile.width, 326/tile.height)
        tile = tile.resize((round(tile.width*scale), round(tile.height*scale)), Image.Resampling.NEAREST)
        sheet.paste(tile, (index*320, 28))
        draw.text((index*320+4, 8), name, fill='black')
    sheet.save(destination/'capture-stages.png')
    composite = Image.alpha_composite(display_image, overlay.resize(frame, Image.Resampling.BILINEAR))
    composite.save(destination/'display-composite.png')
    display_box = ImageChops.lighter(expected_display, actual).getbbox()
    if display_box:
        x0, y0, x1, y1 = display_box
        detail = outline(composite, expected_display, (0, 255, 0)).crop((max(0, x0-16), max(0, y0-16), min(frame[0], x1+16), min(frame[1], y1+16)))
        detail.resize((detail.width*5, detail.height*5), Image.Resampling.NEAREST).save(destination/'display-detail.png')
    delta_x = (display['matrix'][12]-display['unfilteredMatrix'][12])*frame[0]
    delta_y = -(display['matrix'][13]-display['unfilteredMatrix'][13])*frame[1]
    summary = {
        'source': 'predicted RF mask; not pixel truth',
        'capture_media_time': capture['mediaTime'], 'display_media_time': display['mediaTime'],
        'capture_to_display_frame_ms': display['capturedAt']-capture['capturedAt'],
        'capture_to_render_ms': display['renderedAt']-capture['capturedAt'],
        'rf_pixels_video_grid': area(raw),
        'alpha_plane_recall_vs_rf': recall(raw, alpha_plane),
        'geometry_recall_vs_rf': recall(raw, geometry),
        'mesh_alpha_recall_vs_rf': recall(raw, mesh_alpha),
        'alpha_pixels_outside_template_uv_ratio': area(uv_loss)/area(alpha_image) if area(alpha_image) else None,
        'display_smoothing_translation_px': [delta_x, delta_y],
        'display_smoothing_translation_norm_px': math.hypot(delta_x, delta_y),
        'filtered_vs_unfiltered_footprint_iou': iou(expected_display, filtered_display),
        'actual_overlay_vs_software_iou': iou(actual, filtered_display),
        'actual_overlay_area': area(actual),
        'limitations': 'Software nearest-alpha raster ignores culling/depth/mipmaps/antialias; actual overlay alpha >=128 from browser PNG. No anatomical ground truth or accuracy gate implied.',
    }
    (destination/'summary.json').write_text(json.dumps(summary, indent=2, ensure_ascii=False), encoding='utf-8')
    return summary


def self_test():
    identity = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]
    mesh = {'positions': [0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 0], 'uv1': [0, 0, 1, 0, 0, 1, 1, 1], 'indices': [0, 1, 2, 2, 1, 3], 'matrix': identity}
    full = raster([mesh], identity, (8, 8))
    assert area(full) == 64
    top = raster([mesh], identity, (8, 8), [1, 1, 0, 0], 2)
    assert area(top) == 32 and top.getpixel((0, 0)) == 255 and top.getpixel((0, 7)) == 0
    half = raster([mesh], [0.5, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, .25, 0, 0, 1], (8, 8))
    assert area(half) == 32 and recall(full, half) == .5
    assert transform(identity, (.1, .2, .3)) == (.1, .2, .3)
    print('Coverage raster self-test passed')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('trace', nargs='?', type=Path)
    parser.add_argument('--output', type=Path)
    parser.add_argument('--self-test', action='store_true')
    args = parser.parse_args()
    if args.self_test:
        self_test()
    else:
        if args.trace is None or args.output is None:
            parser.error('trace and --output required')
        result = analyse(json.loads(args.trace.read_text(encoding='utf-8')), args.output)
        print(json.dumps(result, indent=2, ensure_ascii=False))
