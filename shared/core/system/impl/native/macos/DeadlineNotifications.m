#import <UserNotifications/UserNotifications.h>
#include <jni.h>

@interface RitmNotificationDelegate : NSObject <UNUserNotificationCenterDelegate>
@end
@implementation RitmNotificationDelegate
- (void)userNotificationCenter:(UNUserNotificationCenter *)center
       willPresentNotification:(UNNotification *)notification
         withCompletionHandler:(void (^)(UNNotificationPresentationOptions))completion {
    completion(UNNotificationPresentationOptionList | UNNotificationPresentationOptionBanner | UNNotificationPresentationOptionSound);
}
@end

// Called serially on an IO thread. Keep an accepted date even when a banner was dismissed.
static BOOL waitForReply(dispatch_semaphore_t signal) {
    return dispatch_semaphore_wait(signal, dispatch_time(DISPATCH_TIME_NOW, 30 * NSEC_PER_SEC)) == 0;
}

static NSString *javaString(JNIEnv *env, jstring value) {
    const jchar *chars = (*env)->GetStringChars(env, value, NULL);
    NSString *result = [NSString stringWithCharacters:chars length:(*env)->GetStringLength(env, value)];
    (*env)->ReleaseStringChars(env, value, chars);
    return result;
}

static NSString *stringAt(JNIEnv *env, jobjectArray array, int index) {
    jstring value = (*env)->GetObjectArrayElement(env, array, index);
    NSString *result = javaString(env, value);
    (*env)->DeleteLocalRef(env, value);
    return result;
}

JNIEXPORT jboolean JNICALL Java_app_assister_core_system_impl_MacSchedule_schedule(
    JNIEnv *env, jobject self, jobjectArray rows) {
    @autoreleasepool {
        UNUserNotificationCenter *center = UNUserNotificationCenter.currentNotificationCenter;
        static RitmNotificationDelegate *delegate;
        if (!delegate) delegate = [RitmNotificationDelegate new];
        center.delegate = delegate;
        NSUserDefaults *defaults = NSUserDefaults.standardUserDefaults;
        NSString *key = @"ritm.deadlines.v1";
        NSMutableDictionary *accepted = [[defaults dictionaryForKey:key] mutableCopy] ?: [NSMutableDictionary new];
        NSMutableDictionary *desired = [NSMutableDictionary new];
        for (int i = 0; i < (*env)->GetArrayLength(env, rows); i += 4) {
            desired[stringAt(env, rows, i)] = @[stringAt(env, rows, i+1), stringAt(env, rows, i+2), stringAt(env, rows, i+3)];
        }
        dispatch_semaphore_t fetched = dispatch_semaphore_create(0);
        __block NSMutableSet *pending = [NSMutableSet new];
        [center getPendingNotificationRequestsWithCompletionHandler:^(NSArray<UNNotificationRequest *> *requests) {
            for (UNNotificationRequest *request in requests)
                if ([request.identifier hasPrefix:@"deadline."]) [pending addObject:request.identifier];
            dispatch_semaphore_signal(fetched);
        }];
        if (!waitForReply(fetched)) return JNI_FALSE;
        NSMutableSet *obsolete = [NSMutableSet setWithArray:accepted.allKeys];
        [obsolete unionSet:pending];
        [obsolete minusSet:[NSSet setWithArray:desired.allKeys]];
        if (obsolete.count) {
            [center removePendingNotificationRequestsWithIdentifiers:obsolete.allObjects];
            [center removeDeliveredNotificationsWithIdentifiers:obsolete.allObjects];
            [accepted removeObjectsForKeys:obsolete.allObjects];
            [defaults setObject:accepted forKey:key];
        }
        if (!desired.count) return JNI_TRUE;
        dispatch_semaphore_t permission = dispatch_semaphore_create(0);
        __block BOOL allowed = NO;
        [center requestAuthorizationWithOptions:UNAuthorizationOptionAlert | UNAuthorizationOptionSound
            completionHandler:^(BOOL granted, NSError *error) {
                allowed = granted;
                dispatch_semaphore_signal(permission);
            }];
        if (!waitForReply(permission) || !allowed) return JNI_FALSE;
        BOOL success = YES;
        for (NSString *identifier in desired) {
            NSArray *row = desired[identifier];
            NSTimeInterval at = [row[0] doubleValue] / 1000.0;
            NSTimeInterval now = NSDate.date.timeIntervalSince1970;
            if (accepted[identifier] && [accepted[identifier] doubleValue] <= now) continue;
            if (at <= now && [pending containsObject:identifier]) continue;
            UNMutableNotificationContent *content = [UNMutableNotificationContent new];
            content.title = row[1];
            content.body = row[2];
            content.sound = UNNotificationSound.defaultSound;
            UNCalendarNotificationTrigger *trigger = nil;
            if (at > now) {
                // Leave time for an authorized, running process to replace the pending request.
                NSTimeInterval delivery = at + ([identifier hasPrefix:@"deadline.cloud_"] ? 2 : 0);
                NSCalendar *calendar = [[NSCalendar alloc] initWithCalendarIdentifier:NSCalendarIdentifierGregorian];
                calendar.timeZone = [NSTimeZone timeZoneForSecondsFromGMT:0];
                NSDateComponents *parts = [calendar components:NSCalendarUnitYear | NSCalendarUnitMonth |
                    NSCalendarUnitDay | NSCalendarUnitHour | NSCalendarUnitMinute | NSCalendarUnitSecond |
                    NSCalendarUnitTimeZone fromDate:[NSDate dateWithTimeIntervalSince1970:delivery]];
                parts.calendar = calendar;
                trigger = [UNCalendarNotificationTrigger triggerWithDateMatchingComponents:parts repeats:NO];
            }
            UNNotificationRequest *request = [UNNotificationRequest requestWithIdentifier:identifier content:content trigger:trigger];
            dispatch_semaphore_t added = dispatch_semaphore_create(0);
            __block BOOL ok = NO;
            [center addNotificationRequest:request withCompletionHandler:^(NSError *error) {
                ok = error == nil;
                dispatch_semaphore_signal(added);
            }];
            if (!waitForReply(added)) return JNI_FALSE;
            if (ok) {
                accepted[identifier] = @(at);
                [defaults setObject:accepted forKey:key];
            } else success = NO;
        }
        return success;
    }
}

// Only replace a still-pending fallback. A sleeping or delayed process must not replay it.
JNIEXPORT void JNICALL Java_app_assister_core_system_impl_MacSchedule_present(
    JNIEnv *env, jobject self, jstring identifier, jstring title, jstring body, jlong at) {
    @autoreleasepool {
        NSTimeInterval due = at / 1000.0;
        if (NSDate.date.timeIntervalSince1970 < due || NSDate.date.timeIntervalSince1970 >= due + 1) return;
        UNUserNotificationCenter *center = UNUserNotificationCenter.currentNotificationCenter;
        NSString *key = javaString(env, identifier);
        dispatch_semaphore_t fetched = dispatch_semaphore_create(0);
        __block BOOL pending = NO;
        [center getPendingNotificationRequestsWithCompletionHandler:^(NSArray<UNNotificationRequest *> *requests) {
            for (UNNotificationRequest *request in requests) {
                if ([request.identifier isEqualToString:key]) { pending = YES; break; }
            }
            dispatch_semaphore_signal(fetched);
        }];
        if (dispatch_semaphore_wait(fetched, dispatch_time(DISPATCH_TIME_NOW, 500 * NSEC_PER_MSEC)) ||
            !pending || NSDate.date.timeIntervalSince1970 >= due + 1) return;
        UNMutableNotificationContent *content = [UNMutableNotificationContent new];
        content.title = javaString(env, title);
        content.body = javaString(env, body);
        content.sound = UNNotificationSound.defaultSound;
        [center addNotificationRequest:[UNNotificationRequest requestWithIdentifier:key content:content trigger:nil]
                withCompletionHandler:nil];
    }
}

// Replace in place so the OS retains the original trigger even without a loaded profile.
JNIEXPORT jboolean JNICALL Java_app_assister_core_system_impl_MacSchedule_redact(
    JNIEnv *env, jobject self, jstring text) {
    @autoreleasepool {
        const jchar *chars = (*env)->GetStringChars(env, text, NULL);
        if (!chars) return JNI_FALSE;
        NSString *hidden = [NSString stringWithCharacters:chars length:(*env)->GetStringLength(env, text)];
        (*env)->ReleaseStringChars(env, text, chars);
        UNUserNotificationCenter *center = UNUserNotificationCenter.currentNotificationCenter;
        dispatch_semaphore_t fetched = dispatch_semaphore_create(0);
        __block NSArray<UNNotificationRequest *> *requests;
        [center getPendingNotificationRequestsWithCompletionHandler:^(NSArray<UNNotificationRequest *> *items) {
            requests = items;
            dispatch_semaphore_signal(fetched);
        }];
        if (!waitForReply(fetched)) return JNI_FALSE;
        dispatch_group_t group = dispatch_group_create();
        NSMutableArray<NSString *> *failed = [NSMutableArray new];
        for (UNNotificationRequest *request in requests) {
            if (![request.identifier hasPrefix:@"deadline.cloud_"] ||
                [request.content.body isEqualToString:hidden]) continue;
            UNMutableNotificationContent *content = [request.content mutableCopy];
            content.body = hidden;
            UNNotificationRequest *replacement = [UNNotificationRequest requestWithIdentifier:request.identifier
                content:content trigger:request.trigger];
            dispatch_group_enter(group);
            [center addNotificationRequest:replacement withCompletionHandler:^(NSError *error) {
                if (!error) {
                    dispatch_group_leave(group);
                    return;
                }
                // Retry a transient failure before withdrawing an unredacted request.
                [center addNotificationRequest:replacement withCompletionHandler:^(NSError *retryError) {
                    if (retryError) {
                        @synchronized (failed) { [failed addObject:request.identifier]; }
                    }
                    dispatch_group_leave(group);
                }];
            }];
        }
        if (dispatch_group_wait(group, dispatch_time(DISPATCH_TIME_NOW, 5 * NSEC_PER_SEC))) return JNI_FALSE;
        if (failed.count) {
            [center removePendingNotificationRequestsWithIdentifiers:failed];
            return JNI_FALSE;
        }
        return JNI_TRUE;
    }
}
