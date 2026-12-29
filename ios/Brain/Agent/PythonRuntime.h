#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

/// The Python interpreter inside the app. There is one per process, and it runs until the app ends.
@interface PythonRuntime : NSObject

/// Starts Python. `home` holds `lib/python3.13`; modules are looked up in `searchPaths` first, in order.
/// Python reaches the app with `_brain_app.ask(request, payload)`, which returns what `answer` does. It runs on the
/// asking thread and may take its time: the rest of Python goes on meanwhile.
/// Does nothing when Python already runs. Never call two at once.
+ (BOOL)startWithHome:(NSString *)home
          searchPaths:(NSArray<NSString *> *)searchPaths
               answer:(NSString * (^)(NSString *request, NSString *payload))answer
                error:(NSError **)error;

/// Calls `module.function(argument)`. The answer is empty when the function returns None.
+ (nullable NSString *)call:(NSString *)function
                   inModule:(NSString *)module
                   argument:(NSString *)argument
                      error:(NSError **)error NS_SWIFT_NAME(call(_:in:argument:));

@end

NS_ASSUME_NONNULL_END
