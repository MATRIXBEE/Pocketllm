// Host-only stand-in for <android/log.h>. Prints to stderr.
#pragma once
#include <cstdarg>
#include <cstdio>
enum { ANDROID_LOG_DEBUG = 3, ANDROID_LOG_INFO = 4, ANDROID_LOG_WARN = 5, ANDROID_LOG_ERROR = 6 };
inline int __android_log_print(int, const char* tag, const char* fmt, ...) {
    va_list ap; va_start(ap, fmt); std::fprintf(stderr, "[%s] ", tag); std::vfprintf(stderr, fmt, ap);
    std::fprintf(stderr, "\n"); va_end(ap); return 0;
}
inline int __android_log_write(int, const char* tag, const char* text) {
    std::fprintf(stderr, "[%s] %s", tag, text); return 0;
}
