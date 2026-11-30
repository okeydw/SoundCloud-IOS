#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN
@interface SCDDiscord : NSObject
+ (BOOL)available NS_SWIFT_NAME(available());
+ (void)open:(NSString *)applicationId NS_SWIFT_NAME(open(_:));
+ (void)login NS_SWIFT_NAME(login());
+ (NSString *)tick NS_SWIFT_NAME(tick());
+ (void)send:(NSString *)name details:(NSString *)details state:(NSString *)state url:(NSString *)url
     artwork:(NSString *)artwork startMs:(int64_t)startMs endMs:(int64_t)endMs NS_SWIFT_NAME(send(_:details:state:url:artwork:startMs:endMs:));
+ (void)clear NS_SWIFT_NAME(clear());
+ (void)close NS_SWIFT_NAME(close());
+ (void)closeSession NS_SWIFT_NAME(closeSession());
@end
NS_ASSUME_NONNULL_END
