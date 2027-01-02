#pragma once
#include <cstdint>
#include <string>

namespace nimbeat {

// Una salida de Windows (D-281). Le pide el audio al motor desde su propio hilo (modelo pull, D-11).
class Output {
public:
    virtual ~Output() = default;
    virtual void stop() = 0;
    // Frames que la salida ya tomó del motor y todavía no suenan.
    virtual int64_t latencyFrames() const = 0;
    virtual std::string statsJson() const = 0;
};

}  // namespace nimbeat
