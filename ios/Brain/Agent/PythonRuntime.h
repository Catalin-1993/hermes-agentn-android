#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

/// The Python interpreter inside the app. There is one per process, and it runs until the app ends.
@interface PythonRuntime : NSObject

/// Starts Python. `home` holds `lib/python3.13`; modules are looked up in `searchPaths` first, in order.
/// Does nothing when Python already runs. Never call two at once.
+ (BOOL)startWithHome:(NSString *)home searchPaths:(NSArray<NSString *> *)searchPaths error:(NSError **)error;

/// Calls `module.function(argument)`. The answer is empty when the function returns None.
+ (nullable NSString *)call:(NSString *)function
                   inModule:(NSString *)module
                   argument:(NSString *)argument
                      error:(NSError **)error NS_SWIFT_NAME(call(_:in:argument:));

@end

NS_ASSUME_NONNULL_END
