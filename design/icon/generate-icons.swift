// Генератор иконки Ritm (вариант 3b): лаймовая R на тёмной плитке.
// Запуск из корня репозитория: swift design/icon/generate-icons.swift
// Геометрия задана здесь один раз; скрипт пишет SVG-исходники, PNG и .icns/.ico для desktop
// и векторы Android. Цвета — токены bg.base, accent и text.primary из design/tokens.json.

import AppKit
import CoreText
import Foundation

let root = URL(fileURLWithPath: FileManager.default.currentDirectoryPath)
let background = CGColor(red: 0x0E / 255.0, green: 0x10 / 255.0, blue: 0x14 / 255.0, alpha: 1)
let accent = CGColor(red: 0xC6 / 255.0, green: 0xF3 / 255.0, blue: 0x6B / 255.0, alpha: 1)
let backgroundHex = "#0E1014"
let accentHex = "#C6F36B"
let wordmarkHex = "#E7EAF0"

// Плитка 100×100, скругление 23. Буква — штрих 10 с круглыми концами, точка — круг r=5.
let tileRadius: CGFloat = 23
let strokeWidth: CGFloat = 10
let letterPath = "M35 74V27h17a12 12 0 0 1 0 24H35"
let legPath = "M51 51l15 23"
let dot = (x: CGFloat(76), y: CGFloat(27), r: CGFloat(5))
/// Габариты буквы с учётом толщины штриха и точки — для центрирования без плитки.
let markBounds = CGRect(x: 30, y: 22, width: 51, height: 57)

func addMark(to path: CGMutablePath) {
    path.move(to: CGPoint(x: 35, y: 74))
    path.addLine(to: CGPoint(x: 35, y: 27))
    path.addLine(to: CGPoint(x: 52, y: 27))
    path.addArc(center: CGPoint(x: 52, y: 39), radius: 12, startAngle: -.pi / 2, endAngle: .pi / 2, clockwise: false)
    path.addLine(to: CGPoint(x: 35, y: 51))
    path.move(to: CGPoint(x: 51, y: 51))
    path.addLine(to: CGPoint(x: 66, y: 74))
}

/// Рисует в системе координат 0…100 с осью y вниз.
func drawMark(_ context: CGContext, color: CGColor, stroke: CGFloat = strokeWidth) {
    let path = CGMutablePath()
    addMark(to: path)
    context.setStrokeColor(color)
    context.setLineWidth(stroke)
    context.setLineCap(.round)
    context.setLineJoin(.round)
    context.addPath(path)
    context.strokePath()
    context.setFillColor(color)
    context.fillEllipse(in: CGRect(x: dot.x - dot.r, y: dot.y - dot.r, width: dot.r * 2, height: dot.r * 2))
}

func drawTile(_ context: CGContext) {
    context.setFillColor(background)
    context.addPath(CGPath(roundedRect: CGRect(x: 0, y: 0, width: 100, height: 100), cornerWidth: tileRadius, cornerHeight: tileRadius, transform: nil))
    context.fillPath()
}

/// PNG size×size: плитка занимает долю `tileScale` холста (macOS оставляет поля по сетке Apple).
func renderTile(size: Int, tileScale: CGFloat) -> Data {
    let context = CGContext(data: nil, width: size, height: size, bitsPerComponent: 8, bytesPerRow: 0,
                            space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
    let side = CGFloat(size) * tileScale
    let inset = (CGFloat(size) - side) / 2
    context.translateBy(x: inset, y: CGFloat(size) - inset)
    context.scaleBy(x: side / 100, y: -side / 100)
    drawTile(context)
    drawMark(context, color: accent)
    return png(context.makeImage()!)
}

func png(_ image: CGImage) -> Data {
    let data = NSMutableData()
    let destination = CGImageDestinationCreateWithData(data, "public.png" as CFString, 1, nil)!
    CGImageDestinationAddImage(destination, image, nil)
    CGImageDestinationFinalize(destination)
    return data as Data
}

func write(_ data: Data, _ path: String) {
    let url = root.appendingPathComponent(path)
    try! FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
    try! data.write(to: url)
}

func write(_ text: String, _ path: String) { write(text.data(using: .utf8)!, path) }

// MARK: SVG-исходники

let markSvg = """
<g fill="none" stroke-width="10" stroke-linecap="round" stroke-linejoin="round"><path d="\(letterPath)"/><path d="\(legPath)"/></g>
"""
write("""
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100">
<rect width="100" height="100" rx="23" fill="\(backgroundHex)"/>
\(markSvg.replacingOccurrences(of: "fill=\"none\"", with: "fill=\"none\" stroke=\"\(accentHex)\""))
<circle cx="76" cy="27" r="5" fill="\(accentHex)"/>
</svg>

""", "design/icon/ritm-icon.svg")
write("""
<svg xmlns="http://www.w3.org/2000/svg" viewBox="30 22 51 57">
\(markSvg.replacingOccurrences(of: "fill=\"none\"", with: "fill=\"none\" stroke=\"#000\""))
<circle cx="76" cy="27" r="5" fill="#000"/>
</svg>

""", "design/icon/ritm-mark.svg")

// MARK: Надпись Ritm — контуры Inter SemiBold; ascent и descent — верх и низ контуров

func wordmarkPathData(fontSize: CGFloat, tracking: CGFloat) -> (data: String, width: CGFloat, ascent: CGFloat, descent: CGFloat) {
    let fontUrl = root.appendingPathComponent("shared/core/ui/src/commonMain/composeResources/font/inter_semibold.ttf")
    let descriptor = (CTFontManagerCreateFontDescriptorsFromURL(fontUrl as CFURL) as! [CTFontDescriptor])[0]
    let font = CTFontCreateWithFontDescriptor(descriptor, fontSize, nil)
    let text = "Ritm" as CFString
    let attributes = [kCTFontAttributeName: font, kCTKernAttributeName: tracking] as CFDictionary
    let line = CTLineCreateWithAttributedString(CFAttributedStringCreate(nil, text, attributes)!)
    let ascent = CTFontGetCapHeight(font)
    let path = CGMutablePath()
    for run in CTLineGetGlyphRuns(line) as! [CTRun] {
        let count = CTRunGetGlyphCount(run)
        var glyphs = [CGGlyph](repeating: 0, count: count)
        var positions = [CGPoint](repeating: .zero, count: count)
        CTRunGetGlyphs(run, CFRange(location: 0, length: count), &glyphs)
        CTRunGetPositions(run, CFRange(location: 0, length: count), &positions)
        for index in 0..<count {
            // Ось y вниз, базовая линия на высоте прописной буквы.
            var transform = CGAffineTransform(a: 1, b: 0, c: 0, d: -1, tx: positions[index].x, ty: ascent)
            if let glyph = CTFontCreatePathForGlyph(font, glyphs[index], &transform) { path.addPath(glyph) }
        }
    }
    let box = path.boundingBoxOfPath
    var out = ""
    func f(_ value: CGFloat) -> String { String(format: "%.2f", value - 0).replacingOccurrences(of: ".00", with: "") }
    func p(_ point: CGPoint) -> String { "\(f(point.x - box.minX)) \(f(point.y))" }
    path.applyWithBlock { element in
        let e = element.pointee
        switch e.type {
        case .moveToPoint: out += "M\(p(e.points[0]))"
        case .addLineToPoint: out += "L\(p(e.points[0]))"
        case .addQuadCurveToPoint: out += "Q\(p(e.points[0])) \(p(e.points[1]))"
        case .addCurveToPoint: out += "C\(p(e.points[0])) \(p(e.points[1])) \(p(e.points[2]))"
        case .closeSubpath: out += "Z"
        @unknown default: break
        }
    }
    return (out, box.width, box.minY, box.maxY)
}

let wordmark = wordmarkPathData(fontSize: 100, tracking: -2.3)
write("""
<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 \(Int(wordmark.ascent.rounded(.down))) \(Int(wordmark.width.rounded(.up))) \(Int((wordmark.descent - wordmark.ascent).rounded(.up)))">
<path fill="\(wordmarkHex)" d="\(wordmark.data)"/>
</svg>

""", "design/icon/ritm-wordmark.svg")

// MARK: Desktop: .icns (сетка Apple: плитка 824 из 1024), .ico, PNG окна и трея

let iconset = root.appendingPathComponent("build/ritm-icon/Ritm.iconset")
try? FileManager.default.removeItem(at: iconset)
try! FileManager.default.createDirectory(at: iconset, withIntermediateDirectories: true)
for base in [16, 32, 128, 256, 512] {
    for scale in [1, 2] {
        let name = scale == 1 ? "icon_\(base)x\(base).png" : "icon_\(base)x\(base)@2x.png"
        try! renderTile(size: base * scale, tileScale: 824.0 / 1024.0).write(to: iconset.appendingPathComponent(name))
    }
}
try! FileManager.default.createDirectory(at: root.appendingPathComponent("apps/desktop/icons"), withIntermediateDirectories: true)
let iconutil = Process()
iconutil.executableURL = URL(fileURLWithPath: "/usr/bin/iconutil")
iconutil.arguments = ["-c", "icns", iconset.path, "-o", root.appendingPathComponent("apps/desktop/icons/Ritm.icns").path]
try! iconutil.run()
iconutil.waitUntilExit()
precondition(iconutil.terminationStatus == 0, "iconutil завершился с ошибкой")

// ICO с PNG внутри (Windows Vista+), плитка на весь холст.
let icoSizes = [16, 24, 32, 48, 64, 256]
let icoImages = icoSizes.map { renderTile(size: $0, tileScale: 1) }
var ico = Data([0, 0, 1, 0, UInt8(icoSizes.count), 0])
var offset = 6 + 16 * icoSizes.count
func le16(_ value: Int) -> [UInt8] { [UInt8(value & 0xFF), UInt8(value >> 8 & 0xFF)] }
func le32(_ value: Int) -> [UInt8] { le16(value & 0xFFFF) + le16(value >> 16) }
for (size, image) in zip(icoSizes, icoImages) {
    ico.append(contentsOf: [UInt8(size == 256 ? 0 : size), UInt8(size == 256 ? 0 : size), 0, 0] + le16(1) + le16(32) + le32(image.count) + le32(offset))
    offset += image.count
}
icoImages.forEach { ico.append($0) }
write(ico, "apps/desktop/icons/Ritm.ico")

write(renderTile(size: 512, tileScale: 824.0 / 1024.0), "apps/desktop/src/desktopMain/resources/ritm/icon.png")
write(renderTile(size: 16, tileScale: 1), "apps/desktop/src/desktopMain/resources/ritm/tray-16.png")
write(renderTile(size: 32, tileScale: 1), "apps/desktop/src/desktopMain/resources/ritm/tray-32.png")

// MARK: Android: адаптивная иконка, сплеш и надпись

let vectorMark = { (color: String) in """
        <path android:pathData="\(letterPath)" android:strokeColor="\(color)" android:strokeWidth="10" android:strokeLineCap="round" android:strokeLineJoin="round" />
        <path android:pathData="\(legPath)" android:strokeColor="\(color)" android:strokeWidth="10" android:strokeLineCap="round" android:strokeLineJoin="round" />
        <path android:pathData="M71,27a5,5 0 1,0 10,0a5,5 0 1,0 -10,0" android:fillColor="\(color)" />
""" }

/// Слой 108×108 dp: видимая маска ~72 dp соответствует плитке 100, поэтому масштаб 0,72.
func adaptiveLayer(color: String) -> String { """
<?xml version="1.0" encoding="utf-8"?>
<!-- Создано design/icon/generate-icons.swift -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <group android:scaleX="0.72" android:scaleY="0.72" android:translateX="18" android:translateY="18">
\(vectorMark(color))
    </group>
</vector>

""" }
write(adaptiveLayer(color: accentHex), "apps/android/src/main/res/drawable/ic_launcher_foreground.xml")
write(adaptiveLayer(color: "#FFFFFFFF"), "apps/android/src/main/res/drawable/ic_launcher_monochrome.xml")

// Иконка сплеша без фона: холст 288 dp, буква по центру и внутри круга 192 dp.
let splashScale: CGFloat = 2
let splashTx = 144 - markBounds.midX * splashScale
let splashTy = 144 - markBounds.midY * splashScale
write("""
<?xml version="1.0" encoding="utf-8"?>
<!-- Создано design/icon/generate-icons.swift -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="288dp"
    android:height="288dp"
    android:viewportWidth="288"
    android:viewportHeight="288">
    <group android:scaleX="\(splashScale)" android:scaleY="\(splashScale)" android:translateX="\(splashTx)" android:translateY="\(splashTy)">
\(vectorMark(accentHex))
    </group>
</vector>

""", "apps/android/src/main/res/drawable/ritm_splash_icon.xml")

// Надпись внизу сплеша Android 12+: холст 200×80 dp, высота надписи 22 dp.
let brandScale: CGFloat = 22 / (wordmark.descent - wordmark.ascent)
let brandHeight = (wordmark.descent - wordmark.ascent) * brandScale
write("""
<?xml version="1.0" encoding="utf-8"?>
<!-- Создано design/icon/generate-icons.swift: надпись Ritm контурами Inter SemiBold -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="200dp"
    android:height="80dp"
    android:viewportWidth="200"
    android:viewportHeight="80">
    <group android:scaleX="\(brandScale)" android:scaleY="\(brandScale)" android:translateX="\(100 - wordmark.width * brandScale / 2)" android:translateY="\(40 - brandHeight / 2 - wordmark.ascent * brandScale)">
        <path android:pathData="\(wordmark.data)" android:fillColor="\(wordmarkHex)" />
    </group>
</vector>

""", "apps/android/src/main/res/drawable/ritm_splash_branding.xml")

print("Иконки Ritm созданы")
