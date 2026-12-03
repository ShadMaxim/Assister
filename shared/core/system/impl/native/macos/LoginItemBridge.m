#import <Foundation/Foundation.h>
#import <ServiceManagement/ServiceManagement.h>
#include <jni.h>

static jstring send(JNIEnv *env, NSString *value) {
    return (*env)->NewStringUTF(env, value.UTF8String);
}

static NSString *statusLine(void) {
    if (@available(macOS 13.0, *)) {
        switch (SMAppService.mainAppService.status) {
            case SMAppServiceStatusEnabled: return @"status=enabled";
            case SMAppServiceStatusNotRegistered: return @"status=disabled";
            case SMAppServiceStatusRequiresApproval: return @"status=requires_approval";
            // Для mainApp новая ad hoc-сборка до первой регистрации возвращает notFound;
            // это эквивалент выключенного запуска, а не отсутствие поддержки macOS.
            case SMAppServiceStatusNotFound: return @"status=disabled";
        }
    }
    return @"status=unavailable";
}

static jstring loginItemStatus(JNIEnv *env, jclass ignored) {
    return send(env, statusLine());
}

static jstring loginItemSetEnabled(JNIEnv *env, jclass ignored, jboolean enabled) {
    if (@available(macOS 13.0, *)) {
        SMAppService *service = SMAppService.mainAppService;
        SMAppServiceStatus status = service.status;
        if ((enabled && status == SMAppServiceStatusEnabled) || (!enabled && status == SMAppServiceStatusNotRegistered)) {
            return send(env, statusLine());
        }
        NSError *error = nil;
        BOOL succeeded = enabled ? [service registerAndReturnError:&error] : [service unregisterAndReturnError:&error];
        if (succeeded) return send(env, statusLine());
        NSString *message = [error.localizedDescription stringByReplacingOccurrencesOfString:@"\n" withString:@" "];
        return send(env, [NSString stringWithFormat:@"error=%@\n%@", message, statusLine()]);
    }
    return send(env, @"status=unavailable");
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_8) != JNI_OK) return JNI_ERR;
    jclass bridge = (*env)->FindClass(env, "app/assister/core/system/impl/macos/MacLoginItemNativeBridge");
    if (bridge == NULL) return JNI_ERR;
    JNINativeMethod methods[] = {
        {"nativeStatus", "()Ljava/lang/String;", (void *)loginItemStatus},
        {"nativeSetEnabled", "(Z)Ljava/lang/String;", (void *)loginItemSetEnabled},
    };
    return (*env)->RegisterNatives(env, bridge, methods, 2) == 0 ? JNI_VERSION_1_8 : JNI_ERR;
}
