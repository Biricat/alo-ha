import Foundation
import NaturalLanguage
import UIKit
#if canImport(Translation)
import Translation
#endif
import Shared

/** Apple's on-device models for the shared code (AppleIntelligence in core's OnDevice). */
final class AppleIntelligenceBridge: NSObject, AppleIntelligence {
    func translationLanguages(done: @escaping ([String]) -> Void) {
        #if canImport(Translation)
        if #available(iOS 26.0, *) {
            Task { done(Array(Set(await LanguageAvailability().supportedLanguages.compactMap { $0.languageCode?.identifier }))) }
            return
        }
        #endif
        done([])
    }

    func translate(texts: [String], from: String, to: String, done: @escaping ([String]?) -> Void) {
        #if canImport(Translation)
        if #available(iOS 26.0, *) {
            Task {
                do {
                    // Only pairs already installed: downloading needs the system's own prompt, which apps can't show from here.
                    let session = TranslationSession(installedSource: Locale.Language(identifier: from), target: Locale.Language(identifier: to))
                    let out = try await session.translations(from: texts.map { TranslationSession.Request(sourceText: $0) })
                    done(out.map { $0.targetText })
                } catch {
                    done(nil)
                }
            }
            return
        }
        #endif
        done(nil)
    }

    func detectLanguage(text: String) -> LanguageGuess? {
        let r = NLLanguageRecognizer()
        r.processString(text)
        guard let best = r.languageHypotheses(withMaximum: 1).first else { return nil }
        return LanguageGuess(code: best.key.rawValue, confidence: Float(best.value))
    }
}
