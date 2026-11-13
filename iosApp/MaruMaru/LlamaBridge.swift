import CryptoKit
import Foundation
import Shared
import llama

/** llama.cpp for the shared code (see LlamaBridge in core): one embedding model, one batch at a time, on its own queue. */
final class LlamaBridgeImpl: NSObject, LlamaBridge {
    private let queue = DispatchQueue(label: "app.marumaru.llama", qos: .utility)
    private var model: OpaquePointer?
    private var ctx: OpaquePointer?
    private var nCtx = 0

    override init() {
        llama_backend_init()
    }

    func load(path: String, threads: Int32, nCtx: Int32, nSeq: Int32) -> Bool {
        queue.sync {
            if let ctx { llama_free(ctx) }
            if let model { llama_model_free(model) }
            ctx = nil; model = nil
            var mp = llama_model_default_params()
            // Mapped from the file, not repacked into a heap copy (half the memory; the system can reclaim it).
            mp.load_mode = LLAMA_LOAD_MODE_MMAP
            mp.use_extra_bufts = false
            #if targetEnvironment(simulator)
            mp.n_gpu_layers = 0  // the simulator has no Metal for llama.cpp
            #endif
            guard let m = llama_model_load_from_file(path, mp) else { return false }
            var cp = llama_context_default_params()
            cp.embeddings = true
            cp.n_ctx = UInt32(nCtx)
            cp.n_batch = UInt32(nCtx)
            cp.n_ubatch = UInt32(nCtx)  // models that read both ways need each text in one micro-batch
            cp.n_seq_max = UInt32(nSeq)
            cp.n_threads = threads
            cp.n_threads_batch = threads
            guard let c = llama_init_from_model(m, cp) else { llama_model_free(m); return false }
            model = m; ctx = c; self.nCtx = Int(nCtx)
            return true
        }
    }

    func embed(texts: [String], done: @escaping ([KotlinFloat]?) -> Void) {
        queue.async { done(self.vectors(texts)?.map { KotlinFloat(value: $0) }) }
    }

    /** One unit-length vector per text, end to end, as jni.cpp does. */
    private func vectors(_ texts: [String]) -> [Float]? {
        guard let model, let ctx, !texts.isEmpty else { return nil }
        let vocab = llama_model_get_vocab(model)
        let per = nCtx / texts.count
        let toks: [[llama_token]] = texts.map { t in
            let c = max(1, Int(-llama_tokenize(vocab, t, Int32(t.utf8.count), nil, 0, true, true)))
            var out = [llama_token](repeating: 0, count: c)
            llama_tokenize(vocab, t, Int32(t.utf8.count), &out, Int32(c), true, true)
            return Array(out.prefix(per))
        }
        var batch = llama_batch_init(Int32(toks.reduce(0) { $0 + $1.count }), 0, 1)
        defer { llama_batch_free(batch) }
        for (i, ts) in toks.enumerated() {
            for (j, t) in ts.enumerated() {
                let k = Int(batch.n_tokens)
                batch.token[k] = t
                batch.pos[k] = llama_pos(j)
                batch.n_seq_id[k] = 1
                batch.seq_id[k]![0] = llama_seq_id(i)
                batch.logits[k] = 1
                batch.n_tokens += 1
            }
        }
        llama_memory_clear(llama_get_memory(ctx), true)
        let encoder = llama_model_has_encoder(model) && !llama_model_has_decoder(model)
        guard (encoder ? llama_encode(ctx, batch) : llama_decode(ctx, batch)) == 0 else { return nil }
        let n = Int(llama_model_n_embd(model))
        var all = [Float]()
        all.reserveCapacity(n * texts.count)
        for i in 0..<texts.count {
            guard let e = llama_get_embeddings_seq(ctx, llama_seq_id(i)) else { return nil }
            var norm: Double = 0
            for d in 0..<n { norm += Double(e[d]) * Double(e[d]) }
            let scale = norm > 0 ? Float(1 / norm.squareRoot()) : 0
            for d in 0..<n { all.append(e[d] * scale) }
        }
        return all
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
