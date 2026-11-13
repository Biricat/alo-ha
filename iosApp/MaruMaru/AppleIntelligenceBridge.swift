import Foundation
import NaturalLanguage
import UIKit
#if canImport(Translation)
import Translation
#endif
import Shared
#if canImport(FoundationModels)
import FoundationModels
#endif

/** Apple's on-device models for the shared code (see AppleIntelligence in core). */
final class AppleIntelligenceBridge: NSObject, AppleIntelligence {
    func describesImages() -> Bool {
        #if canImport(FoundationModels)
        if #available(iOS 27.0, *) {
            if case .available = SystemLanguageModel.default.availability { return true }
        }
        #endif
        return false
    }

    func describeImage(jpeg: Data, language: String, done: @escaping (String?) -> Void) {
        #if canImport(FoundationModels)
        if #available(iOS 27.0, *), let image = UIImage(data: jpeg)?.cgImage {
            Task {
                // A fresh session per picture: a reused one fills its small context window.
                let session = LanguageModelSession()
                let name = Locale.current.localizedString(forLanguageCode: language) ?? language
                let text = try? await session.respond {
                    "Write alt text for this image, for people using screen readers on a social network. One or two concise sentences: what's in it and what matters about it. If it contains meaningful text, include that text. Don't start with \"Image of\" or \"A picture of\". Write it in \(name). Reply with the alt text only."
                    Attachment(image)
                }.content
                done(text?.trimmingCharacters(in: .whitespacesAndNewlines))
            }
            return
        }
        #endif
        done(nil)
    }

    func translationLanguages(done: @escaping ([String]) -> Void) {
        #if canImport(Translation)
        if #available(iOS 18.0, *) {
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

    func writesText() -> Bool {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            if case .available = SystemLanguageModel.default.availability { return true }
        }
        #endif
        return false
    }

    func answer(instructions: String, prompt: String, maxTokens: Int32, done: @escaping (String?) -> Void) {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            Task {
                // A fresh session per post: a reused one fills its context window and carries one post into the next.
                let session = LanguageModelSession(instructions: instructions)
                let text = try? await session.respond(to: prompt, options: GenerationOptions(maximumResponseTokens: Int(maxTokens))).content
                done(text?.trimmingCharacters(in: .whitespacesAndNewlines))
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
