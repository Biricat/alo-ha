import CryptoKit
import Foundation
import Shared
import llama

/** llama.cpp for the shared code (see LlamaBridge in core): one model, one answer at a time, on its own queue. */
final class LlamaBridgeImpl: NSObject, LlamaBridge {
    private let queue = DispatchQueue(label: "app.marumaru.llama", qos: .utility)
    private var model: OpaquePointer?
    private var ctx: OpaquePointer?
    private var nCtx: Int32 = 0
    // What the context holds: the next prompt reuses its common beginning (the fixed instructions).
    private var held: [llama_token] = []

    override init() {
        llama_backend_init()
    }

    func load(path: String, threads: Int32, nCtx: Int32) -> Bool {
        queue.sync {
            if let ctx { llama_free(ctx) }
            if let model { llama_model_free(model) }
            ctx = nil; model = nil; held = []
            var mp = llama_model_default_params()
            #if targetEnvironment(simulator)
            mp.n_gpu_layers = 0  // the simulator has no Metal for llama.cpp
            #endif
            guard let m = llama_model_load_from_file(path, mp) else { return false }
            var cp = llama_context_default_params()
            cp.n_ctx = UInt32(nCtx)
            cp.n_batch = UInt32(nCtx)
            cp.n_threads = threads
            cp.n_threads_batch = threads
            guard let c = llama_init_from_model(m, cp) else { llama_model_free(m); return false }
            model = m; ctx = c; self.nCtx = nCtx
            return true
        }
    }

    func answer(system: String, user: String, prefill: String, maxTokens: Int32, done: @escaping (String?) -> Void) {
        queue.async { done(self.generate(system: system, user: user, prefill: prefill, maxTokens: Int(maxTokens))) }
    }

    private func generate(system: String, user: String, prefill: String, maxTokens: Int) -> String? {
        guard let model, let ctx else { return nil }
        let vocab = llama_model_get_vocab(model)
        let tmpl = llama_model_chat_template(model, nil)
        // The chat template needs C strings that live through the call.
        let prompt: String? = system.withCString { s in
            user.withCString { u in
                "system".withCString { rs in
                    "user".withCString { ru in
                        var msgs = [llama_chat_message(role: rs, content: s), llama_chat_message(role: ru, content: u)]
                        var buf = [CChar](repeating: 0, count: system.utf8.count + user.utf8.count + 1024)
                        var n = llama_chat_apply_template(tmpl, &msgs, 2, true, &buf, Int32(buf.count))
                        if n > Int32(buf.count) {
                            buf = [CChar](repeating: 0, count: Int(n) + 1)
                            n = llama_chat_apply_template(tmpl, &msgs, 2, true, &buf, Int32(buf.count))
                        }
                        guard n >= 0 else { return nil }
                        return String(decoding: buf.prefix(Int(n)).map { UInt8(bitPattern: $0) }, as: UTF8.self)
                    }
                }
            }
        }
        guard let text = prompt.map({ $0 + prefill }) else { return nil }
        let count = -llama_tokenize(vocab, text, Int32(text.utf8.count), nil, 0, true, true)
        guard count > 0, Int(count) + maxTokens <= Int(nCtx) else { return nil }
        var tokens = [llama_token](repeating: 0, count: Int(count))
        llama_tokenize(vocab, text, Int32(text.utf8.count), &tokens, count, true, true)

        var common = 0
        while common < held.count, common < tokens.count - 1, held[common] == tokens[common] { common += 1 }
        let mem = llama_get_memory(ctx)
        if !llama_memory_seq_rm(mem, 0, llama_pos(common), -1) { llama_memory_clear(mem, true); common = 0 }
        held = tokens

        let smpl = llama_sampler_chain_init(llama_sampler_chain_default_params())
        defer { llama_sampler_free(smpl) }
        llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40))
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(0.2))
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(UInt32(LLAMA_DEFAULT_SEED)))

        var out = [UInt8]()
        var rest = Array(tokens[common...])
        var next: llama_token = 0
        for _ in 0..<maxTokens {
            let ok = rest.withUnsafeMutableBufferPointer { p in llama_decode(ctx, llama_batch_get_one(p.baseAddress, Int32(p.count))) == 0 }
            if !ok { break }
            next = llama_sampler_sample(smpl, ctx, -1)
            if llama_vocab_is_eog(vocab, next) { break }
            held.append(next)
            var piece = [CChar](repeating: 0, count: 256)
            let len = llama_token_to_piece(vocab, next, &piece, 256, 0, false)
            if len > 0 { out.append(contentsOf: piece.prefix(Int(len)).map { UInt8(bitPattern: $0) }) }
            rest = [next]
        }
        return String(decoding: out, as: UTF8.self)
    }

    func download(url: String, path: String, sha256: String, progress: @escaping (KotlinFloat) -> Void, done: @escaping (String?) -> Void) {
        Task.detached(priority: .utility) {
            do {
                let dest = URL(fileURLWithPath: path)
                try FileManager.default.createDirectory(at: dest.deletingLastPathComponent(), withIntermediateDirectories: true)
                let part = dest.appendingPathExtension("part")
                FileManager.default.createFile(atPath: part.path, contents: nil)
                let file = try FileHandle(forWritingTo: part)
                let (bytes, response) = try await URLSession.shared.bytes(from: URL(string: url)!)
                guard (response as? HTTPURLResponse)?.statusCode == 200 else { try? file.close(); done("HTTP error"); return }
                let total = max(response.expectedContentLength, 1)
                var hash = SHA256()
                var chunk = Data(); chunk.reserveCapacity(1 << 20)
                var written: Int64 = 0
                for try await b in bytes {
                    chunk.append(b)
                    if chunk.count >= 1 << 20 {
                        hash.update(data: chunk); try file.write(contentsOf: chunk); written += Int64(chunk.count); chunk.removeAll(keepingCapacity: true)
                        progress(KotlinFloat(float: Float(written) / Float(total)))
                    }
                }
                hash.update(data: chunk); try file.write(contentsOf: chunk); try file.close()
                let got = hash.finalize().map { String(format: "%02x", $0) }.joined()
                guard got == sha256 else { try? FileManager.default.removeItem(at: part); done("Download was damaged."); return }
                try? FileManager.default.removeItem(at: dest)
                try FileManager.default.moveItem(at: part, to: dest)
                done(nil)
            } catch {
                done(error.localizedDescription)
            }
        }
    }
}
