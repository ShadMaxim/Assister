import AppKit
import Carbon
var a: EventHotKeyRef?
var b: EventHotKeyRef?
var c: EventHotKeyRef?
let first = EventHotKeyID(signature: OSType(0x41533331), id: 1)
let second = EventHotKeyID(signature: OSType(0x41533332), id: 2)
let third = EventHotKeyID(signature: OSType(0x41533333), id: 3)
let flags = OptionBits(kEventHotKeyExclusive)
let code = UInt32(kVK_ANSI_N)
let modifiers = UInt32(optionKey | cmdKey)
print("first=\(RegisterEventHotKey(code, modifiers, first, GetApplicationEventTarget(), flags, &a))")
print("second=\(RegisterEventHotKey(code, modifiers, second, GetApplicationEventTarget(), flags, &b))")
if let a { print("release=\(UnregisterEventHotKey(a))") }
print("after_release=\(RegisterEventHotKey(code, modifiers, third, GetApplicationEventTarget(), flags, &c))")
if let b { UnregisterEventHotKey(b) }
if let c { UnregisterEventHotKey(c) }
