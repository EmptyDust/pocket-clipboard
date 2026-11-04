import Foundation
import ImageIO

struct RelayImage: Decodable {
    let mime: String
    let data: String?
    let size: Int
    let at: Int64
    let hostedStatus: String?
    let hostedUrl: String?
    let hostedError: String?
}

private struct SessionResponse: Decodable { let code: String }
private struct LatestResponse: Decodable { let image: RelayImage? }

private final class SSEParser {
    private var buffer = Data()

    func append(_ data: Data) -> [RelayImage] {
        buffer.append(data)
        var images: [RelayImage] = []
        let separator = Data([0x0a, 0x0a])
        while let range = buffer.range(of: separator) {
            let eventData = buffer.subdata(in: buffer.startIndex..<range.lowerBound)
            buffer.removeSubrange(buffer.startIndex..<range.upperBound)
            guard let text = String(data: eventData, encoding: .utf8) else { continue }

            var event = ""
            var dataLines: [String] = []
            for rawLine in text.split(separator: "\n", omittingEmptySubsequences: false) {
                let line = rawLine.hasSuffix("\r") ? rawLine.dropLast() : rawLine[...]
                if line.hasPrefix("event:") {
                    event = String(line.dropFirst(6)).trimmingCharacters(in: .whitespaces)
                } else if line.hasPrefix("data:") {
                    var value = String(line.dropFirst(5))
                    if value.first == " " { value.removeFirst() }
                    dataLines.append(value)
                }
            }
            guard event == "image", let payload = dataLines.joined(separator: "\n").data(using: .utf8),
                  let image = try? JSONDecoder().decode(RelayImage.self, from: payload) else { continue }
            images.append(image)
        }
        return images
    }
}

private final class SSEConnection: NSObject, URLSessionDataDelegate {
    private let onReady: () -> Void
    private let onImage: (RelayImage) -> Void
    private let onEnd: () -> Void
    private var session: URLSession!
    private var task: URLSessionDataTask?
    private var ended = false
    private let parser = SSEParser()

    init(url: URL, protocolClasses: [AnyClass]?, onReady: @escaping () -> Void, onImage: @escaping (RelayImage) -> Void, onEnd: @escaping () -> Void) {
        self.onReady = onReady
        self.onImage = onImage
        self.onEnd = onEnd
        super.init()
        let configuration = URLSessionConfiguration.ephemeral
        configuration.timeoutIntervalForRequest = 60
        configuration.timeoutIntervalForResource = 0
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        configuration.urlCache = nil
        configuration.protocolClasses = protocolClasses
        session = URLSession(configuration: configuration, delegate: self, delegateQueue: OperationQueue())
        task = session.dataTask(with: url)
    }

    func start() {
        task?.resume()
    }

    func cancel() {
        guard !ended else { return }
        ended = true
        task?.cancel()
        session.invalidateAndCancel()
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse, completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        guard let response = response as? HTTPURLResponse, response.statusCode == 200 else {
            completionHandler(.cancel)
            finish()
            return
        }
        onReady()
        completionHandler(.allow)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        for image in parser.append(data) { onImage(image) }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        finish()
    }

    private func finish() {
        guard !ended else { return }
        ended = true
        onEnd()
    }
}

// State and callbacks belong to the main thread; JSON/image decoding runs on URLSession's queue.
final class RelayClient {
    var onSession: ((String) -> Void)?
    var onStatus: ((String) -> Void)?
    var onMetadata: ((RelayImage) -> Void)?
    var onImage: ((RelayImage, Data) -> Bool)?
    private let origin: String
    private let session: URLSession
    private let eventProtocolClasses: [AnyClass]?
    private let interval: TimeInterval
    private let fallbackInterval: TimeInterval
    private let eventsEnabled: Bool
    private var task: URLSessionDataTask?
    private var timer: Timer?
    private var sseReconnectTimer: Timer?
    private var sseConnection: SSEConnection?
    private var sseConnectionID: UUID?
    private var sseConnected = false
    private var sseFailures = 0
    private var eventPending = false
    private var generation = UUID()
    private var code = ""
    private var etag: String?
    private var lastImageAt: Int64 = 0
    private var failures = 0
    private(set) var nextDelay: TimeInterval = 0

    init(origin: String, configuration: URLSessionConfiguration = .ephemeral, interval: TimeInterval = 2, eventsEnabled: Bool = true, fallbackInterval: TimeInterval = 10) {
        self.origin = origin
        self.interval = interval
        self.eventsEnabled = eventsEnabled
        self.fallbackInterval = fallbackInterval
        self.eventProtocolClasses = configuration.protocolClasses
        configuration.timeoutIntervalForRequest = 15
        configuration.timeoutIntervalForResource = 30
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        configuration.urlCache = nil
        session = URLSession(configuration: configuration)
    }

    deinit { stop(); session.invalidateAndCancel() }

    func stop() {
        generation = UUID()
        timer?.invalidate(); timer = nil
        sseReconnectTimer?.invalidate(); sseReconnectTimer = nil
        sseConnection?.cancel(); sseConnection = nil; sseConnectionID = nil
        sseConnected = false; sseFailures = 0; eventPending = false
        task?.cancel(); task = nil
    }

    func start() {
        stop()
        code = ""; etag = nil; lastImageAt = 0; failures = 0
        onStatus?("正在创建配对码…")
        createSession()
    }

    private func schedule(_ delay: TimeInterval) {
        nextDelay = delay
        timer?.invalidate()
        timer = Timer.scheduledTimer(withTimeInterval: delay, repeats: false) { [weak self] _ in
            guard let self else { return }
            if self.code.isEmpty { self.createSession() } else { self.poll() }
        }
    }

    private func retry() {
        failures = min(failures + 1, 5)
        onStatus?("连接暂时失败，正在重试…")
        schedule(min(30, interval * pow(2, Double(failures - 1))))
    }

    private func scheduleAfterWork() {
        if eventPending {
            eventPending = false
            poll()
        } else {
            schedule(sseConnected ? fallbackInterval : interval)
        }
    }

    private func recovered() {
        if failures > 0 { onStatus?(lastImageAt > 0 ? "连接已恢复，等待新图片" : "等待手机发送") }
        failures = 0
    }

    private func createSession() {
        let expected = generation
        var request = URLRequest(url: URL(string: "\(origin)/api/session")!)
        request.httpMethod = "POST"
        task = session.dataTask(with: request) { [weak self] data, response, error in
            let result = data.flatMap { try? JSONDecoder().decode(SessionResponse.self, from: $0) }
            DispatchQueue.main.async {
                guard let self, self.generation == expected else { return }
                self.task = nil
                guard error == nil, (response as? HTTPURLResponse)?.statusCode == 201,
                      let result, result.code.range(of: "^\\d{6}$", options: .regularExpression) != nil else { self.retry(); return }
                self.code = result.code; self.failures = 0
                self.onSession?(result.code)
                self.onStatus?("等待手机发送")
                self.connectEvents()
                self.poll()
            }
        }
        task?.resume()
    }

    private func poll() {
        guard task == nil, !code.isEmpty else { return }
        eventPending = false
        timer?.invalidate(); timer = nil
        let expected = generation
        var request = URLRequest(url: URL(string: "\(origin)/api/room/\(code)/latest?meta=1")!)
        if let etag { request.setValue(etag, forHTTPHeaderField: "If-None-Match") }
        task = session.dataTask(with: request) { [weak self] data, response, error in
            let http = response as? HTTPURLResponse
            let decoded = data.flatMap { try? JSONDecoder().decode(LatestResponse.self, from: $0) }
            DispatchQueue.main.async {
                guard let self, self.generation == expected else { return }
                self.task = nil
                if http?.statusCode == 404 { self.start(); return }
                guard error == nil else { self.retry(); return }
                if http?.statusCode == 304 {
                    self.recovered()
                    self.scheduleAfterWork()
                    return
                }
                guard http?.statusCode == 200, let decoded else { self.retry(); return }
                let newTag = http?.value(forHTTPHeaderField: "ETag")
                guard let image = decoded.image else { self.recovered(); self.etag = newTag; self.scheduleAfterWork(); return }
                if image.at > self.lastImageAt { self.download(expected: expected, newTag: newTag) }
                else { self.recovered(); self.etag = newTag; self.onMetadata?(image); self.scheduleAfterWork() }
            }
        }
        task?.resume()
    }

    private func download(expected: UUID, newTag: String?) {
        let url = URL(string: "\(origin)/api/room/\(code)/latest")!
        task = session.dataTask(with: url) { [weak self] data, response, error in
            let http = response as? HTTPURLResponse
            var result: (RelayImage, Data)?
            if error == nil, http?.statusCode == 200, let data, data.count <= 12 * 1024 * 1024,
               let image = try? JSONDecoder().decode(LatestResponse.self, from: data).image,
               let encoded = image.data, let raw = Data(base64Encoded: encoded), raw.count <= 8 * 1024 * 1024,
               let png = Self.clipboardPNG(raw) {
                result = (image, png)
            }
            DispatchQueue.main.async {
                guard let self, self.generation == expected else { return }
                self.task = nil
                if http?.statusCode == 404 { self.start(); return }
                guard let (image, png) = result, self.onImage?(image, png) == true else { self.retry(); return }
                self.lastImageAt = image.at
                self.etag = newTag
                self.failures = 0
                self.scheduleAfterWork()
            }
        }
        task?.resume()
    }

    private func connectEvents() {
        guard eventsEnabled, !code.isEmpty, sseConnection == nil else { return }
        let expected = generation
        let expectedCode = code
        let connectionID = UUID()
        sseConnectionID = connectionID
        let url = URL(string: "\(origin)/api/room/\(code)/events")!
        let connection = SSEConnection(url: url, protocolClasses: eventProtocolClasses, onReady: { [weak self] in
            DispatchQueue.main.async {
                guard let self, self.generation == expected, self.code == expectedCode, self.sseConnectionID == connectionID else { return }
                self.sseConnected = true
                self.sseFailures = 0
                self.sseReconnectTimer?.invalidate(); self.sseReconnectTimer = nil
                self.recovered()
                if self.task == nil { self.schedule(self.fallbackInterval) }
            }
        }, onImage: { [weak self] _ in
            DispatchQueue.main.async {
                guard let self, self.generation == expected, self.code == expectedCode, self.sseConnectionID == connectionID else { return }
                self.eventPending = true
                if self.task == nil {
                    self.eventPending = false
                    self.poll()
                }
            }
        }, onEnd: { [weak self] in
            DispatchQueue.main.async {
                guard let self, self.generation == expected, self.code == expectedCode, self.sseConnectionID == connectionID else { return }
                self.sseConnection = nil
                self.sseConnectionID = nil
                self.sseConnected = false
                self.scheduleSSEReconnect()
                self.eventPending = true
                if self.task == nil {
                    self.eventPending = false
                    self.poll()
                }
            }
        })
        sseConnection = connection
        connection.start()
    }

    private func scheduleSSEReconnect() {
        guard eventsEnabled, !code.isEmpty else { return }
        sseFailures = min(sseFailures + 1, 5)
        let delay = min(30, interval * pow(2, Double(sseFailures - 1)))
        sseReconnectTimer?.invalidate()
        sseReconnectTimer = Timer.scheduledTimer(withTimeInterval: delay, repeats: false) { [weak self] _ in
            guard let self, !self.code.isEmpty, self.sseConnection == nil else { return }
            self.connectEvents()
        }
    }

    private static func clipboardPNG(_ data: Data) -> Data? {
        guard let source = CGImageSourceCreateWithData(data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, [
                kCGImageSourceCreateThumbnailFromImageAlways: true,
                kCGImageSourceCreateThumbnailWithTransform: true,
                kCGImageSourceThumbnailMaxPixelSize: 4096,
                kCGImageSourceShouldCacheImmediately: true
              ] as CFDictionary) else { return nil }
        let output = NSMutableData()
        guard let destination = CGImageDestinationCreateWithData(output, "public.png" as CFString, 1, nil) else { return nil }
        CGImageDestinationAddImage(destination, image, nil)
        guard CGImageDestinationFinalize(destination) else { return nil }
        return output as Data
    }
}
