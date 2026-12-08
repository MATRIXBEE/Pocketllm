#include "utf8_stream.h"
#include <cassert>
#include <cstdio>
#include <string>
using pocketllm::Utf8Stream;
int fails = 0;
#define CHECK(c) do { if (!(c)) { std::printf("FAIL line %d: %s\n", __LINE__, #c); ++fails; } } while (0)
int main() {
    const std::string emoji = "\xF0\x9F\x91\x8B";              // U+1F44B
    const std::string deva  = "\xE0\xA4\xA8";                  // U+0928
    { Utf8Stream s; CHECK(s.push("abc") == "abc"); CHECK(s.pendingBytes() == 0); }
    { Utf8Stream s; std::string out;
      for (char c : emoji) out += s.push(std::string(1, c));
      CHECK(out == emoji); CHECK(s.pendingBytes() == 0); }
    { Utf8Stream s; CHECK(s.push(emoji.substr(0, 2)).empty()); CHECK(s.pendingBytes() == 2);
      CHECK(s.push(emoji.substr(2) + "x") == emoji + "x"); }
    { Utf8Stream s; CHECK(s.push("a" + deva.substr(0, 1)) == "a"); CHECK(s.push(deva.substr(1)) == deva); }
    { Utf8Stream s; CHECK(s.push("\xFF" "a") == "\xEF\xBF\xBD" "a"); }                 // invalid lead
    { Utf8Stream s; CHECK(s.push("\xE0\xA4" "a") == "\xEF\xBF\xBD\xEF\xBF\xBD" "a"); }  // broken seq
    { Utf8Stream s; CHECK(s.push("\xC0\xAF") == "\xEF\xBF\xBD\xEF\xBF\xBD"); }          // overlong
    { Utf8Stream s; CHECK(s.push("\xED\xA0\x80") == "\xEF\xBF\xBD\xEF\xBF\xBD\xEF\xBF\xBD"); } // surrogate
    { Utf8Stream s; s.push(emoji.substr(0, 3)); CHECK(s.flush() == "\xEF\xBF\xBD"); CHECK(s.pendingBytes() == 0); }
    { CHECK(pocketllm::sanitizeUtf8("ok" + emoji) == "ok" + emoji); }
    std::printf(fails == 0 ? "utf8_stream: all tests passed\n" : "utf8_stream: %d failures\n", fails);
    return fails == 0 ? 0 : 1;
}
