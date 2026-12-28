import Foundation
import CoreGraphics
import ImageIO
import Vision
#if canImport(SensitiveContentAnalysis)
import SensitiveContentAnalysis
#endif
import MediaPipeTasksText
import TensorFlowLiteC
import Shared

/** Vision, the bundled NSFW model and the bundled sentence encoder for the shared Classify (ClassifyBridge in Kotlin). */
final class ClassifyBridgeImpl: NSObject, ClassifyBridge {
    private var embedder: TextEmbedder? { if loaded == nil { loaded = Self.load() }; return loaded }
    private var loaded: TextEmbedder?

    private static func load() -> TextEmbedder? {
        guard let path = Bundle.main.path(forResource: "universal_sentence_encoder", ofType: "tflite") else { return nil }
        let options = TextEmbedderOptions()
        options.baseOptions.modelAssetPath = path
        options.l2Normalize = true
        do { return try TextEmbedder(options: options) } catch { NSLog("Alo-ha: sentence encoder failed to load: \(error)"); return nil }
    }
    private let embedLock = NSLock()

    func embed(text: String) -> [KotlinFloat]? {
        let text = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if text.isEmpty { return nil }
        embedLock.lock(); defer { embedLock.unlock() }
        do {
            guard let e = try embedder?.embed(text: text).embeddingResult.embeddings.first?.floatEmbedding else { return nil }
            return e.map { KotlinFloat(value: $0.floatValue) }
        } catch {
            // A failed run can leave MediaPipe's graph broken for every later call: start a fresh one.
            NSLog("Alo-ha: embedding failed: \(error)")
            loaded = nil
            return nil
        }
    }

    func heads() -> String {
        guard let path = Bundle.main.path(forResource: "classifiers", ofType: "json") else { return "" }
        return (try? String(contentsOfFile: path, encoding: .utf8)) ?? ""
    }

    private let queue = DispatchQueue(label: "com.biricat.aloha.classify", qos: .utility, attributes: .concurrent)

    func look(jpeg: Data, nudity: Bool, labels: Bool, done: @escaping (KotlinBoolean, [String], KotlinBoolean) -> Void) {
        let no = KotlinBoolean(value: false), yes = KotlinBoolean(value: true)
        queue.async {
            // Decoded small: the models look at 224 to 300 pixels, and a full photo takes many times the time and memory.
            let small = [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true,
                         kCGImageSourceThumbnailMaxPixelSize: 320] as [CFString: Any]
            guard let src = CGImageSourceCreateWithData(jpeg as CFData, nil),
                  let image = CGImageSourceCreateThumbnailAtIndex(src, 0, small as CFDictionary) else { return done(no, [], no) }
            let names = labels ? Self.labels(image) : []
            if !nudity { return done(yes, names, no) }
            // The bundled model always decides; where the person has Sensitive Content Warning or Communication Safety
            // on, Apple's analysis runs too, and either one is enough to hide the post.
            guard let sensitive = self.nsfw.nude(image) else { return done(no, [], no) }
            if sensitive { return done(yes, names, yes) }
            Self.systemSaysSensitive(image) { sensitive in done(yes, names, KotlinBoolean(value: sensitive)) }
        }
    }

    private static func systemSaysSensitive(_ image: CGImage, done: @escaping (Bool) -> Void) {
        #if canImport(SensitiveContentAnalysis)
        if #available(iOS 17.0, *) {
            let analyzer = SCSensitivityAnalyzer()
            guard analyzer.analysisPolicy != .disabled else { return done(false) }
            Task { done((try? await analyzer.analyzeImage(image))?.isSensitive ?? false) }
            return
        }
        #endif
        done(false)
    }

    // Vision's broad parents ("animal", "outdoor"…) would swamp For you and the topic text; only specific labels are kept.
    private static let broad: Set<String> = ["animal", "outdoor", "indoor", "structure", "people", "adult", "child", "plant", "food", "vehicle", "conveyance",
        "sky", "land", "water", "water_body", "liquid", "material", "clothing", "textile", "document", "machine", "tool", "art", "entertainment",
        "sport", "recreation", "furniture", "container", "celebration", "consumer_electronics", "mammal", "bird", "insect", "reptile", "fish", "flower",
        "tree", "building", "housewares", "kitchen", "accessory", "equipment", "games", "musical_instrument", "office_supplies", "fruit", "vegetable"]

    /** Up to the 3 most specific labels Vision is fairly sure of, as plain words. */
    static func labels(_ image: CGImage) -> [String] {
        #if targetEnvironment(simulator)
        // Vision's classifier never returns on the iOS 27 simulator (no Neural Engine, and the CPU fallback hangs):
        // no labels there. Real devices run it.
        return []
        #else
        let request = VNClassifyImageRequest()
        do { try VNImageRequestHandler(cgImage: image).perform([request]) } catch { NSLog("Alo-ha: Vision failed: \(error)") }
        return (request.results ?? []).filter { $0.confidence >= 0.3 && !broad.contains($0.identifier) }
            .sorted { $0.confidence > $1.confidence }.prefix(3)
            .map { $0.identifier.replacingOccurrences(of: "_", with: " ") }
        #endif
    }

    private let nsfw = Nsfw()
}

/** GantMan's NSFW model (drawings, hentai, neutral, porn, sexy) through LiteRT's C API; one interpreter, used in turn. */
private final class Nsfw {
    private var interpreter: OpaquePointer?
    private let lock = NSLock()

    init() {
        guard let path = Bundle.main.path(forResource: "nsfw_mobilenet", ofType: "tflite"), let model = TfLiteModelCreateFromFile(path) else { return }
        let options = TfLiteInterpreterOptionsCreate()
        TfLiteInterpreterOptionsSetNumThreads(options, 2)
        defer { TfLiteInterpreterOptionsDelete(options) }
        guard let instance = TfLiteInterpreterCreate(model, options) else { return }
        guard TfLiteInterpreterAllocateTensors(instance) == kTfLiteOk else {
            TfLiteInterpreterDelete(instance)
            return
        }
        interpreter = instance
    }

    func nude(_ image: CGImage) -> Bool? {
        let side = 224
        var rgba = [UInt8](repeating: 0, count: side * side * 4)
        guard let ctx = CGContext(data: &rgba, width: side, height: side, bitsPerComponent: 8, bytesPerRow: side * 4,
                                  space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue) else { return nil }
        ctx.draw(image, in: CGRect(x: 0, y: 0, width: side, height: side))
        var input = [Float](repeating: 0, count: side * side * 3)
        for i in 0..<(side * side) { for c in 0..<3 { input[i * 3 + c] = Float(rgba[i * 4 + c]) / 255 } }
        var out = [Float](repeating: 0, count: 5)
        lock.lock(); defer { lock.unlock() }
        guard let interpreter else { return nil }
        let ok = input.withUnsafeBytes { TfLiteTensorCopyFromBuffer(TfLiteInterpreterGetInputTensor(interpreter, 0), $0.baseAddress, $0.count) } == kTfLiteOk
            && TfLiteInterpreterInvoke(interpreter) == kTfLiteOk
            && out.withUnsafeMutableBytes { TfLiteTensorCopyToBuffer(TfLiteInterpreterGetOutputTensor(interpreter, 0), $0.baseAddress, $0.count) } == kTfLiteOk
        guard ok, out.allSatisfy({ $0.isFinite }) else { return nil }
        return Classify.shared.isNude(hentai: out[1], porn: out[3], sexy: out[4])
    }
}
