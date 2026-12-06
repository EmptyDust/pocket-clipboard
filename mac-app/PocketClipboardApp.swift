import Cocoa
import UserNotifications

final class AppDelegate: NSObject, NSApplicationDelegate {
    private static let defaultOrigin = "https://pocket.emptydust.com"
    private static let serverOriginKey = "server_origin"
    var code = ""
    var currentStatus = "正在创建配对码…"
    var latestHostedUrl: String?
    private var latestHostedStatus: String?
    private var window: NSWindow?
    private var receiver: RelayClient!

    func applicationDidFinishLaunching(_ notification: Notification) {
        NSApp.setActivationPolicy(.regular)
        NSApp.mainMenu = makeApplicationMenu()
        requestNotificationPermission()
        receiver = RelayClient(origin: configuredServerOrigin())
        configureReceiver()
        createSession()
        enableLaunchAtLogin()
    }

    func applicationShouldHandleReopen(_ sender: NSApplication, hasVisibleWindows flag: Bool) -> Bool {
        showWindow()
        return true
    }

    func applicationWillTerminate(_ notification: Notification) { receiver.stop() }

    private func makeApplicationMenu() -> NSMenu {
        let mainMenu = NSMenu()
        let appMenuItem = NSMenuItem()
        appMenuItem.title = "Pocket Clipboard"
        let appMenu = NSMenu()
        let settingsItem = NSMenuItem(title: "配置服务器 URL…", action: #selector(showServerSettings), keyEquivalent: ",")
        settingsItem.target = self; appMenu.addItem(settingsItem)
        let refreshItem = NSMenuItem(title: "刷新配对码", action: #selector(refreshCode), keyEquivalent: "n")
        refreshItem.target = self; appMenu.addItem(refreshItem)
        let openItem = NSMenuItem(title: "打开接收窗口", action: #selector(showWindow), keyEquivalent: "o")
        openItem.target = self; appMenu.addItem(openItem)
        let copyLinkItem = NSMenuItem(title: "复制最近图床链接", action: #selector(copyHostedURL), keyEquivalent: "l")
        copyLinkItem.target = self; appMenu.addItem(copyLinkItem)
        appMenu.addItem(.separator())
        let quitItem = NSMenuItem(title: "退出 Pocket Clipboard", action: #selector(quit), keyEquivalent: "q")
        quitItem.target = self; appMenu.addItem(quitItem)
        appMenuItem.submenu = appMenu
        mainMenu.addItem(appMenuItem)
        return mainMenu
    }

    private func refreshWindow() {
        (window?.contentView as? ReceiverView)?.refresh()
    }

    @objc private func showWindow() {
        if window == nil {
            let panel = NSPanel(contentRect: NSRect(x: 0, y: 0, width: 430, height: 300), styleMask: [.titled, .closable], backing: .buffered, defer: false)
            panel.title = "Pocket Clipboard"
            panel.contentView = ReceiverView(delegate: self)
            panel.center(); window = panel
        }
        window?.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)
    }

    @objc func refreshCode() { createSession() }
    @objc private func showServerSettings() {
        let field = NSTextField(string: configuredServerOrigin())
        field.placeholderString = "https://pocket.emptydust.com"
        field.alignment = .left
        field.frame = NSRect(x: 0, y: 0, width: 340, height: 24)

        while true {
            let alert = NSAlert()
            alert.messageText = "配置服务器 URL"
            alert.informativeText = "服务器 URL 将同时用于创建配对码和接收图片。"
            alert.accessoryView = field
            alert.addButton(withTitle: "保存")
            alert.addButton(withTitle: "取消")
            alert.window.initialFirstResponder = field
            guard alert.runModal() == .alertFirstButtonReturn else { return }
            guard let origin = normalizedServerOrigin(field.stringValue) else {
                let error = NSAlert()
                error.messageText = "服务器 URL 无效"
                error.informativeText = "请输入带 http:// 或 https:// 的服务器地址，且不要包含查询参数。"
                error.addButton(withTitle: "返回修改")
                error.runModal()
                continue
            }
            UserDefaults.standard.set(origin, forKey: Self.serverOriginKey)
            receiver.stop()
            receiver = RelayClient(origin: origin)
            configureReceiver()
            currentStatus = "正在连接服务器…"
            createSession()
            refreshWindow()
            return
        }
    }

    @objc func copyHostedURL() {
        guard let latestHostedUrl else { currentStatus = "还没有可复制的图床链接"; refreshWindow(); return }
        NSPasteboard.general.clearContents(); NSPasteboard.general.setString(latestHostedUrl, forType: .string)
        currentStatus = "已复制图床链接"; refreshWindow()
    }
    @objc private func quit() { NSApp.terminate(nil) }

    private func configuredServerOrigin() -> String {
        guard let saved = UserDefaults.standard.string(forKey: Self.serverOriginKey), let normalized = normalizedServerOrigin(saved) else { return Self.defaultOrigin }
        return normalized
    }

    private func normalizedServerOrigin(_ raw: String) -> String? {
        let value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty, let url = URL(string: value), let scheme = url.scheme?.lowercased(), ["http", "https"].contains(scheme), url.host != nil, url.user == nil, url.query == nil, url.fragment == nil else { return nil }
        var normalized = value
        while normalized.hasSuffix("/") { normalized.removeLast() }
        return normalized
    }

    private func configureReceiver() {
        receiver.onSession = { [weak self] code in
            guard let self else { return }
            self.code = code; self.refreshWindow(); self.showWindow()
        }
        receiver.onStatus = { [weak self] status in
            self?.currentStatus = status; self?.refreshWindow()
        }
        receiver.onImage = { [weak self] image, png in
            guard let self else { return false }
            let pasteboard = NSPasteboard.general
            pasteboard.clearContents()
            guard pasteboard.setData(png, forType: .png) else { return false }
            self.latestHostedUrl = image.hostedUrl
            self.latestHostedStatus = image.hostedStatus
            self.currentStatus = self.statusText(for: image); self.refreshWindow()
            self.sendNotification(size: image.size)
            return true
        }
        receiver.onMetadata = { [weak self] image in
            guard let self, image.hostedStatus != self.latestHostedStatus || image.hostedUrl != self.latestHostedUrl else { return }
            self.latestHostedStatus = image.hostedStatus
            self.latestHostedUrl = image.hostedUrl
            self.currentStatus = self.statusText(for: image); self.refreshWindow()
        }
    }

    private func createSession() {
        code = ""
        latestHostedUrl = nil
        latestHostedStatus = nil
        receiver.start()
    }

    private func statusText(for image: RelayImage) -> String {
        switch image.hostedStatus {
        case "completed": return "已自动复制 · 图床归档完成"
        case "pending": return "已自动复制 · 图床归档中…"
        case "failed": return "已自动复制 · 图床归档失败"
        default: return "已自动复制 · \(formatSize(image.size))"
        }
    }

    private func requestNotificationPermission() {
        let center = UNUserNotificationCenter.current()
        center.requestAuthorization(options: [.alert, .sound]) { [weak self] granted, error in
            guard granted, error == nil else {
                DispatchQueue.main.async { self?.currentStatus = "等待手机发送（通知未授权）"; self?.refreshWindow() }
                return
            }
            self?.sendTestNotification()
        }
    }

    private func sendTestNotification() {
        let content = UNMutableNotificationContent()
        content.title = "Pocket Clipboard"
        content.body = "通知已开启，收到图片后会自动提示"
        content.sound = .default
        let request = UNNotificationRequest(identifier: "pocket-clipboard-ready", content: content, trigger: nil)
        UNUserNotificationCenter.current().add(request)
    }

    private func sendNotification(size: Int) {
        let content = UNMutableNotificationContent()
        content.title = "Pocket Clipboard"
        content.body = "已接收图片并写入剪贴板 · \(formatSize(size))"
        content.sound = .default
        let request = UNNotificationRequest(identifier: UUID().uuidString, content: content, trigger: nil)
        UNUserNotificationCenter.current().add(request)
    }

    private func formatSize(_ bytes: Int) -> String { bytes > 1024 * 1024 ? String(format: "%.1f MB", Double(bytes) / 1048576) : "\(bytes / 1024) KB" }

    private func enableLaunchAtLogin() {
        let directory = FileManager.default.homeDirectoryForCurrentUser.appendingPathComponent("Library/LaunchAgents")
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let plist = directory.appendingPathComponent("com.emptydust.pocketclipboard.plist")
        guard let executable = Bundle.main.executablePath else { return }
        // Preserve an existing login-start preference while disabling restart-on-exit.
        let existing = try? Data(contentsOf: plist)
        var settings = existing.flatMap { try? PropertyListSerialization.propertyList(from: $0, format: nil) as? [String: Any] } ?? [:]
        settings["Label"] = "com.emptydust.pocketclipboard"
        settings["ProgramArguments"] = [executable]
        if settings["RunAtLoad"] == nil { settings["RunAtLoad"] = true }
        settings["KeepAlive"] = false
        if let data = try? PropertyListSerialization.data(fromPropertyList: settings, format: .xml, options: 0) {
            try? data.write(to: plist, options: .atomic)
        }
    }
}

final class ReceiverView: NSView {
    weak var delegate: AppDelegate?
    private let codeLabel = NSTextField(labelWithString: "生成中…")
    private let statusLabel = NSTextField(labelWithString: "正在连接服务")
    private let refreshCodeButton = NSButton(title: "刷新配对码", target: nil, action: nil)
    private let linkLabel = NSTextField(labelWithString: "图床链接将在归档完成后出现")
    private let copyLinkButton = NSButton(title: "复制图床链接", target: nil, action: nil)

    init(delegate: AppDelegate) {
        self.delegate = delegate; super.init(frame: .zero); wantsLayer = true
        codeLabel.font = .systemFont(ofSize: 42, weight: .bold); codeLabel.alignment = .center; codeLabel.textColor = .systemOrange
        statusLabel.alignment = .center; statusLabel.textColor = .secondaryLabelColor
        refreshCodeButton.target = delegate; refreshCodeButton.action = #selector(AppDelegate.refreshCode)
        linkLabel.alignment = .center; linkLabel.textColor = .secondaryLabelColor; linkLabel.lineBreakMode = .byTruncatingMiddle
        copyLinkButton.target = delegate; copyLinkButton.action = #selector(AppDelegate.copyHostedURL); copyLinkButton.isEnabled = false
        let title = NSTextField(labelWithString: "Pocket Clipboard"); title.font = .systemFont(ofSize: 20, weight: .semibold); title.alignment = .center
        let stack = NSStackView(views: [title, codeLabel, statusLabel, refreshCodeButton, linkLabel, copyLinkButton]); stack.orientation = .vertical; stack.spacing = 10; stack.translatesAutoresizingMaskIntoConstraints = false
        addSubview(stack); NSLayoutConstraint.activate([stack.centerXAnchor.constraint(equalTo: centerXAnchor), stack.centerYAnchor.constraint(equalTo: centerYAnchor), stack.widthAnchor.constraint(equalTo: widthAnchor, constant: -40)])
        refresh()
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) has not been implemented") }
    func refresh() {
        guard let delegate else { return }
        codeLabel.stringValue = delegate.code.isEmpty ? "生成中…" : delegate.code
        statusLabel.stringValue = delegate.currentStatus
        linkLabel.stringValue = delegate.latestHostedUrl ?? "图床链接将在归档完成后出现"
        copyLinkButton.isEnabled = delegate.latestHostedUrl != nil
    }
}
