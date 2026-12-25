#pragma once
#include <cstdio>
#include <string>

namespace nimbeat {

// Constructor mínimo de JSON para los informes que van a Kotlin.
class Json {
public:
    Json& begin() { s_ += '{'; first_ = true; return *this; }
    Json& end() { s_ += '}'; first_ = false; return *this; }
    Json& beginArray(const char* k) { key(k); s_ += '['; first_ = true; return *this; }
    Json& endArray() { s_ += ']'; first_ = false; return *this; }
    Json& beginObject(const char* k) { key(k); s_ += '{'; first_ = true; return *this; }
    Json& beginItem() { sep(); s_ += '{'; first_ = true; return *this; }
    Json& str(const char* k, const std::string& v) { key(k); quote(v); return *this; }
    Json& num(const char* k, double v) { key(k); char b[64]; snprintf(b, sizeof b, "%.10g", v); s_ += b; return *this; }
    Json& num(const char* k, long long v) { key(k); s_ += std::to_string(v); return *this; }
    Json& num(const char* k, unsigned long long v) { key(k); s_ += std::to_string(v); return *this; }
    Json& num(const char* k, int v) { return num(k, (long long)v); }
    Json& num(const char* k, unsigned v) { return num(k, (unsigned long long)v); }
    Json& num(const char* k, unsigned long v) { return num(k, (unsigned long long)v); }
    Json& num(const char* k, long v) { return num(k, (long long)v); }
    Json& boolean(const char* k, bool v) { key(k); s_ += v ? "true" : "false"; return *this; }
    Json& raw(const char* k, const std::string& json) { key(k); s_ += json; return *this; }
    Json& itemStr(const std::string& v) { sep(); quote(v); return *this; }
    Json& itemNum(long long v) { sep(); s_ += std::to_string(v); return *this; }
    const std::string& text() const { return s_; }

private:
    void sep() { if (!first_) s_ += ','; first_ = false; }
    void key(const char* k) { sep(); quote(k); s_ += ':'; }
    void quote(const std::string& v) {
        s_ += '"';
        for (char c : v) {
            switch (c) {
                case '"': s_ += "\\\""; break;
                case '\\': s_ += "\\\\"; break;
                case '\n': s_ += "\\n"; break;
                case '\r': s_ += "\\r"; break;
                case '\t': s_ += "\\t"; break;
                default:
                    if ((unsigned char)c < 0x20) { char b[8]; snprintf(b, sizeof b, "\\u%04x", c); s_ += b; }
                    else s_ += c;
            }
        }
        s_ += '"';
    }
    std::string s_;
    bool first_ = true;
};

}  // namespace nimbeat
