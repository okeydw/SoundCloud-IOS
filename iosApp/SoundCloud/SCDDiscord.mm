#import "SCDDiscord.h"
#if __has_include(<discord_partner_sdk/discordpp.h>)
#import <Security/Security.h>
#define DISCORDPP_IMPLEMENTATION
#include <discord_partner_sdk/discordpp.h>
#include <cerrno>
#include <cstdlib>
#include "ListeningActivity.hpp"

namespace {
using Client = discordpp::Client;
using Result = discordpp::ClientResult;
std::unique_ptr<Client> client;
uint64_t applicationId, generation, publication;
NSString *phase = @"idle";
bool ready = false;
bool refreshing = false;
bool connecting = false;
NSTimeInterval retryAt = 0;
NSTimeInterval authTimeoutAt = 0;

NSDictionary *tokenQuery() {
    return @{(__bridge id)kSecClass: (__bridge id)kSecClassGenericPassword,
             (__bridge id)kSecAttrService: @"com.scd.ios.discord-presence",
             (__bridge id)kSecAttrAccount: @"refresh"};
}

std::string readToken() {
    NSMutableDictionary *q = [tokenQuery() mutableCopy];
    q[(__bridge id)kSecReturnData] = @YES;
    CFTypeRef value = nullptr;
    if (SecItemCopyMatching((__bridge CFDictionaryRef)q, &value) != errSecSuccess) return {};
    NSData *data = CFBridgingRelease(value);
    if (!data || !data.bytes || data.length == 0) return {};
    return std::string(static_cast<const char *>(data.bytes), data.length);
}

void saveToken(const std::string& token) {
    if (token.empty()) return;
    NSData *data = [NSData dataWithBytes:token.data() length:token.size()];
    NSDictionary *attributes = @{(__bridge id)kSecValueData: data,
        (__bridge id)kSecAttrAccessible: (__bridge id)kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly};
    if (SecItemUpdate((__bridge CFDictionaryRef)tokenQuery(), (__bridge CFDictionaryRef)attributes) == errSecItemNotFound) {
        NSMutableDictionary *q = [tokenQuery() mutableCopy];
        [q addEntriesFromDictionary:attributes];
        SecItemAdd((__bridge CFDictionaryRef)q, nullptr);
    }
}

void scheduleRetry() {
    phase = @"connecting";
    retryAt = NSProcessInfo.processInfo.systemUptime + 30;
}

Client::TokenExchangeCallback exchanged(uint64_t active, bool fromRefresh) {
    return [active, fromRefresh](Result result, std::string access, std::string refresh,
            discordpp::AuthorizationTokenType type, int32_t, std::string) {
        if (active != generation || !client) return;
        refreshing = false;
        authTimeoutAt = 0;
        if (!result.Successful()) {
            const int code = static_cast<int>(result.Status());
            if (!fromRefresh || code == 400 || code == 401 || code == 403) {
                if (fromRefresh) SecItemDelete((__bridge CFDictionaryRef)tokenQuery());
                phase = @"login";
            } else scheduleRetry();
            return;
        }
        saveToken(refresh);
        client->UpdateToken(type, access, [active](Result updated) {
            if (active != generation || !client) return;
            if (!updated.Successful()) { scheduleRetry(); return; }
            retryAt = 0;
            if (ready) phase = @"ready";
            if (!ready && !connecting) {
                connecting = true;
                client->Connect();
            }
        });
    };
}

void refreshSession() {
    if (!client || refreshing) return;
    const auto saved = readToken();
    if (saved.empty()) { phase = @"login"; return; }
    refreshing = true;
    phase = @"connecting";
    client->RefreshToken(applicationId, saved, exchanged(generation, true));
}

void endSession() {
    ++generation;
    ++publication;
    if (client) {
        client->ClearRichPresence();
        client->Disconnect();
        discordpp::RunCallbacks();
        client.reset();
    }
    ready = false;
    connecting = false;
    refreshing = false;
    retryAt = 0;
    authTimeoutAt = 0;
    phase = @"idle";
}
}

@implementation SCDDiscord
+ (BOOL)available { return YES; }

+ (void)open:(NSString *)appId {
    endSession();
    const char *raw = appId.UTF8String;
    if (!raw || !*raw) return;
    char *end = nullptr;
    errno = 0;
    const unsigned long long parsed = std::strtoull(raw, &end, 10);
    if (errno != 0 || end == raw || *end != '\0' || parsed == 0) return;
    applicationId = static_cast<uint64_t>(parsed);
    const auto active = generation;
    client = std::make_unique<Client>();
    client->SetApplicationId(applicationId);
    client->SetStatusChangedCallback([active](Client::Status status, Client::Error, int32_t) {
        if (generation != active) return;
        ready = status == Client::Status::Ready;
        if (ready) {
            connecting = false;
            retryAt = 0;
            authTimeoutAt = 0;
            phase = @"ready";
        } else if (status == Client::Status::Disconnected) {
            connecting = false;
            if (![phase isEqualToString:@"login"]) scheduleRetry();
        } else if (![phase isEqualToString:@"login"]) {
            phase = @"connecting";
        }
    });
    client->SetTokenExpirationCallback([active] { if (generation == active) refreshSession(); });
    refreshSession();
}

+ (void)login {
    if (!client || ![phase isEqualToString:@"login"]) return;
    phase = @"connecting";
    authTimeoutAt = NSProcessInfo.processInfo.systemUptime + 120;
    const auto active = generation;
    auto verifier = client->CreateAuthorizationCodeVerifier();
    discordpp::AuthorizationArgs args;
    args.SetClientId(applicationId);
    args.SetScopes(Client::GetDefaultPresenceScopes());
    args.SetCodeChallenge(verifier.Challenge());
    client->Authorize(args, [active, proof = verifier.Verifier()](Result result, std::string code, std::string redirect) {
        if (active != generation || !client) return;
        authTimeoutAt = 0;
        if (!result.Successful()) { phase = @"login"; return; }
        client->GetToken(applicationId, code, proof, redirect, exchanged(active, false));
    });
}

+ (NSString *)tick {
    if (!client) return @"idle";
    discordpp::RunCallbacks();
    const NSTimeInterval now = NSProcessInfo.processInfo.systemUptime;
    if (authTimeoutAt > 0 && now >= authTimeoutAt) {
        authTimeoutAt = 0;
        if ([phase isEqualToString:@"connecting"]) phase = @"login";
    }
    if (retryAt > 0 && now >= retryAt) {
        retryAt = 0;
        refreshSession();
    }
    return phase;
}

+ (void)send:(NSString *)name details:(NSString *)details state:(NSString *)state url:(NSString *)url
     artwork:(NSString *)artwork startMs:(int64_t)startMs endMs:(int64_t)endMs {
    if (!client || !ready) return;
    const auto pending = ++publication;
    phase = @"sending";
    client->UpdateRichPresence(listening(name.UTF8String, details.UTF8String, state.UTF8String, url.UTF8String,
                                        artwork.UTF8String, startMs, endMs),
        [pending](Result result) {
            if (pending == publication && ready) phase = result.Successful() ? @"connected" : @"error";
        });
}

+ (void)clear {
    ++publication;
    if (client && ready) { client->ClearRichPresence(); phase = @"ready"; }
}
+ (void)closeSession { endSession(); }
+ (void)close { endSession(); SecItemDelete((__bridge CFDictionaryRef)tokenQuery()); }
@end
#else
@implementation SCDDiscord
+ (BOOL)available { return NO; }
+ (void)open:(NSString *)appId {}
+ (void)login {}
+ (NSString *)tick { return @"unavailable"; }
+ (void)send:(NSString *)name details:(NSString *)details state:(NSString *)state url:(NSString *)url
     artwork:(NSString *)artwork startMs:(int64_t)startMs endMs:(int64_t)endMs {}
+ (void)clear {}
+ (void)closeSession {}
+ (void)close {}
@end
#endif
