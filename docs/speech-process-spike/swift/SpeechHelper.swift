import Foundation

func respond(_ object: [String: String]) {
    let data = try! JSONSerialization.data(withJSONObject: object, options: [.sortedKeys])
    print(String(decoding: data, as: UTF8.self))
    fflush(stdout)
}

while let line = readLine() {
    switch line {
    case "success":
        respond(["status": "success", "text": "Тестовая фраза"])
    case "error":
        respond(["status": "error", "message": "Распознавание недоступно"])
    case "wait":
        respond(["status": "ready"])
        while true { Thread.sleep(forTimeInterval: 1) }
    default:
        respond(["status": "error", "message": "Неизвестная команда"])
    }
}
