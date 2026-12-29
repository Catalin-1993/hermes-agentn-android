#import "PythonRuntime.h"

#import <Python/Python.h>
#import <os/log.h>

static NSString *const PythonErrorDomain = @"Python";

static NSError *ErrorWithMessage(NSString *message) {
    return [NSError errorWithDomain:PythonErrorDomain code:1 userInfo:@{NSLocalizedDescriptionKey : message}];
}

static NSString *StringFromPython(PyObject *object) {
    const char *text = object ? PyUnicode_AsUTF8(object) : NULL;
    if (text == NULL) {
        PyErr_Clear();
        return nil;
    }
    return @(text);
}

/// Takes the pending Python exception. Its traceback goes to the device log, its last line to the caller.
static NSError *TakePythonError(void) {
    PyObject *exception = PyErr_GetRaisedException();
    PyObject *module = PyImport_ImportModule("traceback");
    PyObject *lines = module ? PyObject_CallMethod(module, "format_exception", "O", exception) : NULL;
    PyObject *separator = PyUnicode_FromString("");
    PyObject *traceback = lines ? PyUnicode_Join(separator, lines) : NULL;
    PyObject *summary = PyObject_Str(exception);
    os_log_error(OS_LOG_DEFAULT, "Python: %{public}@", StringFromPython(traceback) ?: @"no traceback");

    NSString *message = StringFromPython(summary);
    if (message.length == 0) {
        message = @(Py_TYPE(exception)->tp_name);
    }
    Py_XDECREF(summary);
    Py_XDECREF(traceback);
    Py_XDECREF(separator);
    Py_XDECREF(lines);
    Py_XDECREF(module);
    Py_XDECREF(exception);
    PyErr_Clear();
    return ErrorWithMessage(message);
}

// MARK: - The module Python asks the app through

static NSString * (^AnswerPython)(NSString *request, NSString *payload);

static PyObject *Ask(PyObject *module, PyObject *arguments) {
    const char *request, *payload;
    if (!PyArg_ParseTuple(arguments, "ss", &request, &payload)) {
        return NULL;
    }
    NSString *answer;
    PyThreadState *state = PyEval_SaveThread();
    @autoreleasepool {
        answer = AnswerPython(@(request), @(payload));
    }
    PyEval_RestoreThread(state);
    return PyUnicode_FromString(answer.UTF8String);
}

static PyMethodDef AppFunctions[] = {{"ask", Ask, METH_VARARGS, NULL}, {NULL, NULL, 0, NULL}};
static PyModuleDef AppModule = {PyModuleDef_HEAD_INIT, "_brain_app", NULL, 0, AppFunctions};

static PyObject *MakeAppModule(void) {
    return PyModuleDef_Init(&AppModule);
}

@implementation PythonRuntime

+ (BOOL)startWithHome:(NSString *)home
          searchPaths:(NSArray<NSString *> *)searchPaths
               answer:(NSString * (^)(NSString *request, NSString *payload))answer
                error:(NSError **)error {
    if (Py_IsInitialized()) {
        return YES;
    }
    AnswerPython = answer;
    PyImport_AppendInittab("_brain_app", MakeAppModule); // has to come before Python starts
    // Isolated: nothing from the environment or the user's folders changes how Python starts.
    PyPreConfig preconfig;
    PyPreConfig_InitIsolatedConfig(&preconfig);
    preconfig.utf8_mode = 1;
    PyStatus status = Py_PreInitialize(&preconfig);

    PyConfig config;
    PyConfig_InitIsolatedConfig(&config);
    config.write_bytecode = 0; // the app bundle is read-only
    if (!PyStatus_Exception(status)) {
        status = PyConfig_SetBytesString(&config, &config.home, home.fileSystemRepresentation);
    }
    // Python finds its native modules, which iOS keeps in Frameworks/, relative to the executable.
    if (!PyStatus_Exception(status)) {
        status = PyConfig_SetBytesString(&config, &config.executable,
                                         NSBundle.mainBundle.executablePath.fileSystemRepresentation);
    }
    if (!PyStatus_Exception(status)) {
        status = Py_InitializeFromConfig(&config);
    }
    PyConfig_Clear(&config);
    if (PyStatus_Exception(status)) {
        if (error) {
            *error = ErrorWithMessage(@(status.err_msg ?: "Python did not start."));
        }
        return NO;
    }

    PyObject *path = PySys_GetObject("path"); // borrowed
    [searchPaths enumerateObjectsUsingBlock:^(NSString *searchPath, NSUInteger index, BOOL *stop) {
        PyObject *entry = PyUnicode_DecodeFSDefault(searchPath.fileSystemRepresentation);
        PyList_Insert(path, (Py_ssize_t)index, entry);
        Py_XDECREF(entry);
    }];
    // Lets Python's own threads run, and other threads call in.
    PyEval_SaveThread();
    return YES;
}

+ (nullable NSString *)call:(NSString *)function
                   inModule:(NSString *)module
                   argument:(NSString *)argument
                      error:(NSError **)error {
    PyGILState_STATE state = PyGILState_Ensure();
    NSString *answer = nil;
    PyObject *imported = PyImport_ImportModule(module.UTF8String);
    PyObject *result = imported ? PyObject_CallMethod(imported, function.UTF8String, "s", argument.UTF8String) : NULL;
    if (result != NULL) {
        answer = result == Py_None ? @"" : StringFromPython(result);
    }
    if (answer == nil && error) {
        *error = result ? ErrorWithMessage(@"The function did not return text.") : TakePythonError();
    }
    Py_XDECREF(result);
    Py_XDECREF(imported);
    PyGILState_Release(state);
    return answer;
}

@end
