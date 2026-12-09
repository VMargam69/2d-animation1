#include <jni.h>
#include <android/log.h>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

#include "pocketpy.h"
#include "pk_compat_rewriter.hpp"

#define LOG_TAG "FrameCraftPy"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

constexpr int kMaxScriptOps = 500;
constexpr int64_t kWatchdogTimeoutMs = 3000;

std::mutex g_vm_mutex;
bool g_vm_initialized = false;

struct ExecutionContext {
    std::vector<std::string> opsJson;
    std::string stdoutLog;
    std::string sceneSummary;
    std::string characterListCsv;
    std::string animationsCatalogCsv;
    int opCount = 0;
    bool budgetExceeded = false;
};

ExecutionContext* g_ctx = nullptr;

std::string jsonEscape(const std::string& input) {
    std::string out;
    out.reserve(input.size() + 16);
    for (unsigned char c : input) {
        switch (c) {
            case '"':  out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    std::snprintf(buf, sizeof(buf), "\\u%04x", static_cast<unsigned int>(c));
                    out += buf;
                } else {
                    out.push_back(static_cast<char>(c));
                }
                break;
        }
    }
    return out;
}

std::string formatFloat(double val) {
    if (!std::isfinite(val)) return "0.0";
    char buf[64];
    std::snprintf(buf, sizeof(buf), "%.4f", val);
    return std::string(buf);
}

bool readStrArg(py_Ref ref, std::string& out, const char* fallback = "") {
    if (py_isnone(ref)) {
        out = fallback;
        return true;
    }
    if (py_isstr(ref)) {
        const char* s = py_tostr(ref);
        out = s ? std::string(s) : std::string(fallback);
        return true;
    }
    if (py_isint(ref)) {
        out = std::to_string(py_toint(ref));
        return true;
    }
    if (py_isfloat(ref)) {
        out = formatFloat(py_tofloat(ref));
        return true;
    }
    if (py_isbool(ref)) {
        out = py_tobool(ref) ? "true" : "false";
        return true;
    }
    py_exception(tp_TypeError, "Expected string argument");
    return false;
}

bool readFloatArg(py_Ref ref, double& out, double fallback = 0.0) {
    if (py_isnone(ref)) {
        out = fallback;
        return true;
    }
    py_f64 v = fallback;
    if (!py_castfloat(ref, &v)) return false;
    out = static_cast<double>(v);
    return true;
}

bool readIntArg(py_Ref ref, int64_t& out, int64_t fallback = 0) {
    if (py_isnone(ref)) {
        out = fallback;
        return true;
    }
    if (py_isint(ref)) {
        out = py_toint(ref);
        return true;
    }
    if (py_isfloat(ref)) {
        out = static_cast<int64_t>(py_tofloat(ref));
        return true;
    }
    py_exception(tp_TypeError, "Expected integer argument");
    return false;
}

bool readBoolArg(py_Ref ref, bool& out, bool fallback = false) {
    if (py_isnone(ref)) {
        out = fallback;
        return true;
    }
    if (py_isbool(ref)) {
        out = py_tobool(ref);
        return true;
    }
    if (py_isint(ref)) {
        out = py_toint(ref) != 0;
        return true;
    }
    py_exception(tp_TypeError, "Expected boolean argument");
    return false;
}

bool requireNonEmpty(const char* fnName, const char* argName, const std::string& val) {
    if (!val.empty()) return true;
    py_exception(tp_ValueError, "%s(): '%s' is required and cannot be empty", fnName, argName);
    return false;
}

bool pushOp(const std::string& opName, const std::string& argsJsonBody) {
    if (!g_ctx) {
        py_exception(tp_RuntimeError, "fpy runtime context missing");
        return false;
    }
    if (g_ctx->opCount >= kMaxScriptOps) {
        g_ctx->budgetExceeded = true;
        py_exception(tp_RuntimeError, "Sandbox limit reached: max 500 fpy operations per script");
        return false;
    }
    g_ctx->opCount++;
    std::string entry = "{\"op\":\"" + jsonEscape(opName) + "\",\"args\":{" + argsJsonBody + "}}";
    g_ctx->opsJson.push_back(std::move(entry));
    return true;
}

std::string kvStr(const char* key, const std::string& value) {
    return "\"" + std::string(key) + "\":\"" + jsonEscape(value) + "\"";
}

std::string kvNum(const char* key, double value) {
    return "\"" + std::string(key) + "\":" + formatFloat(value);
}

std::string kvInt(const char* key, int64_t value) {
    return "\"" + std::string(key) + "\":" + std::to_string(value);
}

std::string kvBool(const char* key, bool value) {
    return "\"" + std::string(key) + "\":" + (value ? "true" : "false");
}

void onPocketPyPrint(const char* text) {
    if (!g_ctx || !text) return;
    if (g_ctx->stdoutLog.size() < 16384) {
        g_ctx->stdoutLog.append(text);
    }
}

void onPocketPyFlush() {}

// ======================== 32 fpy.* NATIVE BINDINGS ========================

// 1. set_project(name, ratio='16:9', fps=30)
bool fpy_set_project(int argc, py_StackRef argv) {
    std::string name, ratio;
    int64_t fps = 30;
    if (!readStrArg(py_arg(0), name, "Untitled 2D Film")) return false;
    if (!readStrArg(py_arg(1), ratio, "16:9")) return false;
    if (!readIntArg(py_arg(2), fps, 30)) return false;
    std::string body = kvStr("name", name) + "," + kvStr("ratio", ratio) + "," + kvInt("fps", fps);
    if (!pushOp("set_project", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 2. add_scene(name, duration=6.0, bg_top='#1A2438', bg_bottom='#2F4162', bg_asset='')
bool fpy_add_scene(int argc, py_StackRef argv) {
    std::string name, bgTop, bgBottom, bgAsset;
    double duration = 6.0;
    if (!readStrArg(py_arg(0), name, "Scene 1")) return false;
    if (!readFloatArg(py_arg(1), duration, 6.0)) return false;
    if (!readStrArg(py_arg(2), bgTop, "#1A2438")) return false;
    if (!readStrArg(py_arg(3), bgBottom, "#2F4162")) return false;
    if (!readStrArg(py_arg(4), bgAsset, "")) return false;
    std::string body = kvStr("name", name) + "," + kvNum("duration", duration) + "," +
        kvStr("bg_top", bgTop) + "," + kvStr("bg_bottom", bgBottom) + "," + kvStr("bg_asset", bgAsset);
    if (!pushOp("add_scene", body)) return false;
    py_newstr(py_retval(), name.c_str());
    return true;
}

// 3. set_background(top_hex='#1A2438', bottom_hex='#2F4162', asset_id='')
bool fpy_set_background(int argc, py_StackRef argv) {
    std::string topHex, botHex, assetId;
    if (!readStrArg(py_arg(0), topHex, "#1A2438")) return false;
    if (!readStrArg(py_arg(1), botHex, "#2F4162")) return false;
    if (!readStrArg(py_arg(2), assetId, "")) return false;
    std::string body = kvStr("top_hex", topHex) + "," + kvStr("bottom_hex", botHex) + "," + kvStr("asset_id", assetId);
    if (!pushOp("set_background", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 4. set_weather(style='NONE', intensity=0.6)
bool fpy_set_weather(int argc, py_StackRef argv) {
    std::string style;
    double intensity = 0.6;
    if (!readStrArg(py_arg(0), style, "NONE")) return false;
    if (!readFloatArg(py_arg(1), intensity, 0.6)) return false;
    std::string body = kvStr("style", style) + "," + kvNum("intensity", intensity);
    if (!pushOp("set_weather", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 5. set_vfx(style='NONE', color_grade='NONE', chroma_key='NONE')
bool fpy_set_vfx(int argc, py_StackRef argv) {
    std::string style, grade, chroma;
    if (!readStrArg(py_arg(0), style, "NONE")) return false;
    if (!readStrArg(py_arg(1), grade, "NONE")) return false;
    if (!readStrArg(py_arg(2), chroma, "NONE")) return false;
    std::string body = kvStr("style", style) + "," + kvStr("color_grade", grade) + "," + kvStr("chroma_key", chroma);
    if (!pushOp("set_vfx", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 6. add_character(name, x=0.5, y=0.65, scale=1.0, orientation='FRONT', preset='IDLE', expression='NEUTRAL', start=0.0, duration=0.0, character_id='')
bool fpy_add_character(int argc, py_StackRef argv) {
    std::string name, orient, preset, expr, charId;
    double x = 0.5, y = 0.65, scale = 1.0, start = 0.0, duration = 0.0;
    if (!readStrArg(py_arg(0), name, "Hero")) return false;
    if (!readFloatArg(py_arg(1), x, 0.5)) return false;
    if (!readFloatArg(py_arg(2), y, 0.65)) return false;
    if (!readFloatArg(py_arg(3), scale, 1.0)) return false;
    if (!readStrArg(py_arg(4), orient, "FRONT")) return false;
    if (!readStrArg(py_arg(5), preset, "IDLE")) return false;
    if (!readStrArg(py_arg(6), expr, "NEUTRAL")) return false;
    if (!readFloatArg(py_arg(7), start, 0.0)) return false;
    if (!readFloatArg(py_arg(8), duration, 0.0)) return false;
    if (!readStrArg(py_arg(9), charId, "")) return false;
    std::string body = kvStr("name", name) + "," + kvNum("x", x) + "," + kvNum("y", y) + "," +
        kvNum("scale", scale) + "," + kvStr("orientation", orient) + "," + kvStr("preset", preset) + "," +
        kvStr("expression", expr) + "," + kvNum("start", start) + "," + kvNum("duration", duration) + "," +
        kvStr("character_id", charId);
    if (!pushOp("add_character", body)) return false;
    py_newstr(py_retval(), name.c_str());
    return true;
}

// 7. set_action(target='', preset='IDLE', expression='AUTO', orientation='', full_body_id='')
bool fpy_set_action(int argc, py_StackRef argv) {
    std::string target, preset, expr, orient, fbId;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!requireNonEmpty("set_action", "target", target)) return false;
    if (!readStrArg(py_arg(1), preset, "IDLE")) return false;
    if (!readStrArg(py_arg(2), expr, "AUTO")) return false;
    if (!readStrArg(py_arg(3), orient, "")) return false;
    if (!readStrArg(py_arg(4), fbId, "")) return false;
    std::string body = kvStr("target", target) + "," + kvStr("preset", preset) + "," +
        kvStr("expression", expr) + "," + kvStr("orientation", orient) + "," + kvStr("full_body_id", fbId);
    if (!pushOp("set_action", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 8. talk(target='', text='', start=0.0, duration=2.5, expression='TALKING', orientation='', bubble_style='SPEECH', camera_shot='CLOSE_UP')
bool fpy_talk(int argc, py_StackRef argv) {
    std::string target, text, expr, orient, bubble, shot;
    double start = 0.0, duration = 2.5;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!readStrArg(py_arg(1), text, "")) return false;
    if (!requireNonEmpty("talk", "target", target)) return false;
    if (!requireNonEmpty("talk", "text", text)) return false;
    if (!readFloatArg(py_arg(2), start, 0.0)) return false;
    if (!readFloatArg(py_arg(3), duration, 2.5)) return false;
    if (!readStrArg(py_arg(4), expr, "TALKING")) return false;
    if (!readStrArg(py_arg(5), orient, "")) return false;
    if (!readStrArg(py_arg(6), bubble, "SPEECH")) return false;
    if (!readStrArg(py_arg(7), shot, "CLOSE_UP")) return false;
    std::string body = kvStr("target", target) + "," + kvStr("text", text) + "," +
        kvNum("start", start) + "," + kvNum("duration", duration) + "," +
        kvStr("expression", expr) + "," + kvStr("orientation", orient) + "," +
        kvStr("bubble_style", bubble) + "," + kvStr("camera_shot", shot);
    if (!pushOp("talk", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 9. walk_to(target='', to_x=0.5, to_y=-1.0, start=0.0, duration=2.0, orientation='', preset='WALK')
bool fpy_walk_to(int argc, py_StackRef argv) {
    std::string target, orient, preset;
    double toX = 0.5, toY = -1.0, start = 0.0, duration = 2.0;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!requireNonEmpty("walk_to", "target", target)) return false;
    if (!readFloatArg(py_arg(1), toX, 0.5)) return false;
    if (!readFloatArg(py_arg(2), toY, -1.0)) return false;
    if (!readFloatArg(py_arg(3), start, 0.0)) return false;
    if (!readFloatArg(py_arg(4), duration, 2.0)) return false;
    if (!readStrArg(py_arg(5), orient, "")) return false;
    if (!readStrArg(py_arg(6), preset, "WALK")) return false;
    std::string body = kvStr("target", target) + "," + kvNum("to_x", toX) + "," +
        kvNum("to_y", toY) + "," + kvNum("start", start) + "," + kvNum("duration", duration) + "," +
        kvStr("orientation", orient) + "," + kvStr("preset", preset);
    if (!pushOp("walk_to", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 10. set_orientation(target='', orientation='FRONT', flip_x=False)
bool fpy_set_orientation(int argc, py_StackRef argv) {
    std::string target, orient;
    bool flipX = false;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!requireNonEmpty("set_orientation", "target", target)) return false;
    if (!readStrArg(py_arg(1), orient, "FRONT")) return false;
    if (!readBoolArg(py_arg(2), flipX, false)) return false;
    std::string body = kvStr("target", target) + "," + kvStr("orientation", orient) + "," + kvBool("flip_x", flipX);
    if (!pushOp("set_orientation", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 11. set_expression(target='', expression='NEUTRAL', mouth='', eye='', brow='')
bool fpy_set_expression(int argc, py_StackRef argv) {
    std::string target, expr, mouth, eye, brow;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!requireNonEmpty("set_expression", "target", target)) return false;
    if (!readStrArg(py_arg(1), expr, "NEUTRAL")) return false;
    if (!readStrArg(py_arg(2), mouth, "")) return false;
    if (!readStrArg(py_arg(3), eye, "")) return false;
    if (!readStrArg(py_arg(4), brow, "")) return false;
    std::string body = kvStr("target", target) + "," + kvStr("expression", expr) + "," +
        kvStr("mouth", mouth) + "," + kvStr("eye", eye) + "," + kvStr("brow", brow);
    if (!pushOp("set_expression", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 12. set_hand_pose(target='', left='OPEN', right='OPEN')
bool fpy_set_hand_pose(int argc, py_StackRef argv) {
    std::string target, left, right;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!requireNonEmpty("set_hand_pose", "target", target)) return false;
    if (!readStrArg(py_arg(1), left, "OPEN")) return false;
    if (!readStrArg(py_arg(2), right, "OPEN")) return false;
    std::string body = kvStr("target", target) + "," + kvStr("left", left) + "," + kvStr("right", right);
    if (!pushOp("set_hand_pose", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 13. pose_ik(target='', head=0.0, torso=0.0, l_arm=0.0, l_forearm=0.0, r_arm=0.0, r_forearm=0.0, l_leg=0.0, r_leg=0.0)
bool fpy_pose_ik(int argc, py_StackRef argv) {
    std::string target;
    double head = 0, torso = 0, lArm = 0, lFore = 0, rArm = 0, rFore = 0, lLeg = 0, rLeg = 0;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!requireNonEmpty("pose_ik", "target", target)) return false;
    if (!readFloatArg(py_arg(1), head, 0.0)) return false;
    if (!readFloatArg(py_arg(2), torso, 0.0)) return false;
    if (!readFloatArg(py_arg(3), lArm, 0.0)) return false;
    if (!readFloatArg(py_arg(4), lFore, 0.0)) return false;
    if (!readFloatArg(py_arg(5), rArm, 0.0)) return false;
    if (!readFloatArg(py_arg(6), rFore, 0.0)) return false;
    if (!readFloatArg(py_arg(7), lLeg, 0.0)) return false;
    if (!readFloatArg(py_arg(8), rLeg, 0.0)) return false;
    std::string body = kvStr("target", target) + "," + kvNum("head", head) + "," + kvNum("torso", torso) + "," +
        kvNum("l_arm", lArm) + "," + kvNum("l_forearm", lFore) + "," + kvNum("r_arm", rArm) + "," +
        kvNum("r_forearm", rFore) + "," + kvNum("l_leg", lLeg) + "," + kvNum("r_leg", rLeg);
    if (!pushOp("pose_ik", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 14. move(target='', x=0.5, y=0.65, scale=-1.0, rotation=0.0, opacity=-1.0)
bool fpy_move(int argc, py_StackRef argv) {
    std::string target;
    double x = 0.5, y = 0.65, scale = -1.0, rot = 0.0, opacity = -1.0;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!requireNonEmpty("move", "target", target)) return false;
    if (!readFloatArg(py_arg(1), x, 0.5)) return false;
    if (!readFloatArg(py_arg(2), y, 0.65)) return false;
    if (!readFloatArg(py_arg(3), scale, -1.0)) return false;
    if (!readFloatArg(py_arg(4), rot, 0.0)) return false;
    if (!readFloatArg(py_arg(5), opacity, -1.0)) return false;
    std::string body = kvStr("target", target) + "," + kvNum("x", x) + "," + kvNum("y", y) + "," +
        kvNum("scale", scale) + "," + kvNum("rotation", rot) + "," + kvNum("opacity", opacity);
    if (!pushOp("move", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 15. add_keyframe(target='', t=0.0, x=-1.0, y=-1.0, scale=-1.0, rotation=0.0, opacity=-1.0, easing='EASE_IN_OUT')
bool fpy_add_keyframe(int argc, py_StackRef argv) {
    std::string target, easing;
    double t = 0.0, x = -1.0, y = -1.0, scale = -1.0, rot = 0.0, opacity = -1.0;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!requireNonEmpty("add_keyframe", "target", target)) return false;
    if (!readFloatArg(py_arg(1), t, 0.0)) return false;
    if (!readFloatArg(py_arg(2), x, -1.0)) return false;
    if (!readFloatArg(py_arg(3), y, -1.0)) return false;
    if (!readFloatArg(py_arg(4), scale, -1.0)) return false;
    if (!readFloatArg(py_arg(5), rot, 0.0)) return false;
    if (!readFloatArg(py_arg(6), opacity, -1.0)) return false;
    if (!readStrArg(py_arg(7), easing, "EASE_IN_OUT")) return false;
    std::string body = kvStr("target", target) + "," + kvNum("t", t) + "," + kvNum("x", x) + "," +
        kvNum("y", y) + "," + kvNum("scale", scale) + "," + kvNum("rotation", rot) + "," +
        kvNum("opacity", opacity) + "," + kvStr("easing", easing);
    if (!pushOp("add_keyframe", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 16. set_motion_path(target='', points_csv='', auto_orient=False)
bool fpy_set_motion_path(int argc, py_StackRef argv) {
    std::string target, ptsCsv;
    bool autoOrient = false;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!readStrArg(py_arg(1), ptsCsv, "")) return false;
    if (!requireNonEmpty("set_motion_path", "target", target)) return false;
    if (!requireNonEmpty("set_motion_path", "points_csv", ptsCsv)) return false;
    if (!readBoolArg(py_arg(2), autoOrient, false)) return false;
    std::string body = kvStr("target", target) + "," + kvStr("points_csv", ptsCsv) + "," + kvBool("auto_orient", autoOrient);
    if (!pushOp("set_motion_path", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 17. add_prop(name='Prop', prop_type='TREE', x=0.5, y=0.65, scale=1.0, start=0.0, duration=0.0, sway=False)
bool fpy_add_prop(int argc, py_StackRef argv) {
    std::string name, propType;
    double x = 0.5, y = 0.65, scale = 1.0, start = 0.0, duration = 0.0;
    bool sway = false;
    if (!readStrArg(py_arg(0), name, "Prop")) return false;
    if (!readStrArg(py_arg(1), propType, "TREE")) return false;
    if (!readFloatArg(py_arg(2), x, 0.5)) return false;
    if (!readFloatArg(py_arg(3), y, 0.65)) return false;
    if (!readFloatArg(py_arg(4), scale, 1.0)) return false;
    if (!readFloatArg(py_arg(5), start, 0.0)) return false;
    if (!readFloatArg(py_arg(6), duration, 0.0)) return false;
    if (!readBoolArg(py_arg(7), sway, false)) return false;
    std::string body = kvStr("name", name) + "," + kvStr("prop_type", propType) + "," +
        kvNum("x", x) + "," + kvNum("y", y) + "," + kvNum("scale", scale) + "," +
        kvNum("start", start) + "," + kvNum("duration", duration) + "," + kvBool("sway", sway);
    if (!pushOp("add_prop", body)) return false;
    py_newstr(py_retval(), name.c_str());
    return true;
}

// 18. add_svg_asset(name='SvgProp', asset_type='PROP', svg_xml='', x=0.5, y=0.65, scale=1.0, start=0.0, duration=0.0)
bool fpy_add_svg_asset(int argc, py_StackRef argv) {
    std::string name, assetType, svgXml;
    double x = 0.5, y = 0.65, scale = 1.0, start = 0.0, duration = 0.0;
    if (!readStrArg(py_arg(0), name, "SvgProp")) return false;
    if (!readStrArg(py_arg(1), assetType, "PROP")) return false;
    if (!readStrArg(py_arg(2), svgXml, "")) return false;
    if (!requireNonEmpty("add_svg_asset", "svg_xml", svgXml)) return false;
    if (!readFloatArg(py_arg(3), x, 0.5)) return false;
    if (!readFloatArg(py_arg(4), y, 0.65)) return false;
    if (!readFloatArg(py_arg(5), scale, 1.0)) return false;
    if (!readFloatArg(py_arg(6), start, 0.0)) return false;
    if (!readFloatArg(py_arg(7), duration, 0.0)) return false;
    std::string body = kvStr("name", name) + "," + kvStr("asset_type", assetType) + "," +
        kvStr("svg_xml", svgXml) + "," + kvNum("x", x) + "," + kvNum("y", y) + "," +
        kvNum("scale", scale) + "," + kvNum("start", start) + "," + kvNum("duration", duration);
    if (!pushOp("add_svg_asset", body)) return false;
    py_newstr(py_retval(), name.c_str());
    return true;
}

// 19. add_text(text='', x=0.5, y=0.86, start=0.0, duration=2.5, style='SUBTITLE', color='#FFFFFF', font_size=1.0)
bool fpy_add_text(int argc, py_StackRef argv) {
    std::string text, style, color;
    double x = 0.5, y = 0.86, start = 0.0, duration = 2.5, fontSize = 1.0;
    if (!readStrArg(py_arg(0), text, "")) return false;
    if (!requireNonEmpty("add_text", "text", text)) return false;
    if (!readFloatArg(py_arg(1), x, 0.5)) return false;
    if (!readFloatArg(py_arg(2), y, 0.86)) return false;
    if (!readFloatArg(py_arg(3), start, 0.0)) return false;
    if (!readFloatArg(py_arg(4), duration, 2.5)) return false;
    if (!readStrArg(py_arg(5), style, "SUBTITLE")) return false;
    if (!readStrArg(py_arg(6), color, "#FFFFFF")) return false;
    if (!readFloatArg(py_arg(7), fontSize, 1.0)) return false;
    std::string body = kvStr("text", text) + "," + kvNum("x", x) + "," + kvNum("y", y) + "," +
        kvNum("start", start) + "," + kvNum("duration", duration) + "," +
        kvStr("style", style) + "," + kvStr("color", color) + "," + kvNum("font_size", fontSize);
    if (!pushOp("add_text", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 20. add_shape(name, kind='CIRCLE', x=0.5, y=0.5, scale=1.0, color='#38BDF8', start=0.0, duration=0.0)
bool fpy_add_shape(int argc, py_StackRef argv) {
    std::string name, kind, color;
    double x = 0.5, y = 0.5, scale = 1.0, start = 0.0, duration = 0.0;
    if (!readStrArg(py_arg(0), name, "Shape")) return false;
    if (!readStrArg(py_arg(1), kind, "CIRCLE")) return false;
    if (!readFloatArg(py_arg(2), x, 0.5)) return false;
    if (!readFloatArg(py_arg(3), y, 0.5)) return false;
    if (!readFloatArg(py_arg(4), scale, 1.0)) return false;
    if (!readStrArg(py_arg(5), color, "#38BDF8")) return false;
    if (!readFloatArg(py_arg(6), start, 0.0)) return false;
    if (!readFloatArg(py_arg(7), duration, 0.0)) return false;
    std::string body = kvStr("name", name) + "," + kvStr("kind", kind) + "," +
        kvNum("x", x) + "," + kvNum("y", y) + "," + kvNum("scale", scale) + "," +
        kvStr("color", color) + "," + kvNum("start", start) + "," + kvNum("duration", duration);
    if (!pushOp("add_shape", body)) return false;
    py_newstr(py_retval(), name.c_str());
    return true;
}

// 21. set_layer_order(target='', z_index=0, visible=True, blend_mode='NORMAL')
bool fpy_set_layer_order(int argc, py_StackRef argv) {
    std::string target, blend;
    int64_t zIndex = 0;
    bool visible = true;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!requireNonEmpty("set_layer_order", "target", target)) return false;
    if (!readIntArg(py_arg(1), zIndex, 0)) return false;
    if (!readBoolArg(py_arg(2), visible, true)) return false;
    if (!readStrArg(py_arg(3), blend, "NORMAL")) return false;
    std::string body = kvStr("target", target) + "," + kvInt("z_index", zIndex) + "," +
        kvBool("visible", visible) + "," + kvStr("blend_mode", blend);
    if (!pushOp("set_layer_order", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 22. duplicate_clip(target='', new_name='Copy', offset_x=0.1, offset_y=0.0)
bool fpy_duplicate_clip(int argc, py_StackRef argv) {
    std::string target, newName;
    double ox = 0.1, oy = 0.0;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!requireNonEmpty("duplicate_clip", "target", target)) return false;
    if (!readStrArg(py_arg(1), newName, "Copy")) return false;
    if (!readFloatArg(py_arg(2), ox, 0.1)) return false;
    if (!readFloatArg(py_arg(3), oy, 0.0)) return false;
    std::string body = kvStr("target", target) + "," + kvStr("new_name", newName) + "," +
        kvNum("offset_x", ox) + "," + kvNum("offset_y", oy);
    if (!pushOp("duplicate_clip", body)) return false;
    py_newstr(py_retval(), newName.c_str());
    return true;
}

// 23. delete_clip(target='')
bool fpy_delete_clip(int argc, py_StackRef argv) {
    std::string target;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!requireNonEmpty("delete_clip", "target", target)) return false;
    if (!pushOp("delete_clip", kvStr("target", target))) return false;
    py_newnone(py_retval());
    return true;
}

// 24. set_camera(x=0.5, y=0.5, zoom=1.0, rotation=0.0)
bool fpy_set_camera(int argc, py_StackRef argv) {
    double x = 0.5, y = 0.5, zoom = 1.0, rot = 0.0;
    if (!readFloatArg(py_arg(0), x, 0.5)) return false;
    if (!readFloatArg(py_arg(1), y, 0.5)) return false;
    if (!readFloatArg(py_arg(2), zoom, 1.0)) return false;
    if (!readFloatArg(py_arg(3), rot, 0.0)) return false;
    std::string body = kvNum("x", x) + "," + kvNum("y", y) + "," + kvNum("zoom", zoom) + "," + kvNum("rotation", rot);
    if (!pushOp("set_camera", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 25. add_camera_key(t=0.0, x=0.5, y=0.5, zoom=1.0, rotation=0.0, easing='EASE_IN_OUT')
bool fpy_add_camera_key(int argc, py_StackRef argv) {
    double t = 0.0, x = 0.5, y = 0.5, zoom = 1.0, rot = 0.0;
    std::string easing;
    if (!readFloatArg(py_arg(0), t, 0.0)) return false;
    if (!readFloatArg(py_arg(1), x, 0.5)) return false;
    if (!readFloatArg(py_arg(2), y, 0.5)) return false;
    if (!readFloatArg(py_arg(3), zoom, 1.0)) return false;
    if (!readFloatArg(py_arg(4), rot, 0.0)) return false;
    if (!readStrArg(py_arg(5), easing, "EASE_IN_OUT")) return false;
    std::string body = kvNum("t", t) + "," + kvNum("x", x) + "," + kvNum("y", y) + "," +
        kvNum("zoom", zoom) + "," + kvNum("rotation", rot) + "," + kvStr("easing", easing);
    if (!pushOp("add_camera_key", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 26. add_camera_shot(start=0.0, duration=2.5, shot_type='MEDIUM', focus_target='', zoom=-1.0, pan_x=0.0, pan_y=0.0)
bool fpy_add_camera_shot(int argc, py_StackRef argv) {
    double start = 0.0, duration = 2.5, zoom = -1.0, panX = 0.0, panY = 0.0;
    std::string shotType, focus;
    if (!readFloatArg(py_arg(0), start, 0.0)) return false;
    if (!readFloatArg(py_arg(1), duration, 2.5)) return false;
    if (!readStrArg(py_arg(2), shotType, "MEDIUM")) return false;
    if (!readStrArg(py_arg(3), focus, "")) return false;
    if (!readFloatArg(py_arg(4), zoom, -1.0)) return false;
    if (!readFloatArg(py_arg(5), panX, 0.0)) return false;
    if (!readFloatArg(py_arg(6), panY, 0.0)) return false;
    std::string body = kvNum("start", start) + "," + kvNum("duration", duration) + "," +
        kvStr("shot_type", shotType) + "," + kvStr("focus_target", focus) + "," +
        kvNum("zoom", zoom) + "," + kvNum("pan_x", panX) + "," + kvNum("pan_y", panY);
    if (!pushOp("add_camera_shot", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 27. set_camera_preset(preset='STATIC')
bool fpy_set_camera_preset(int argc, py_StackRef argv) {
    std::string preset;
    if (!readStrArg(py_arg(0), preset, "STATIC")) return false;
    if (!pushOp("set_camera_preset", kvStr("preset", preset))) return false;
    py_newnone(py_retval());
    return true;
}

// 28. set_transition(style='CROSSFADE', duration=0.5)
bool fpy_set_transition(int argc, py_StackRef argv) {
    std::string style;
    double duration = 0.5;
    if (!readStrArg(py_arg(0), style, "CROSSFADE")) return false;
    if (!readFloatArg(py_arg(1), duration, 0.5)) return false;
    std::string body = kvStr("style", style) + "," + kvNum("duration", duration);
    if (!pushOp("set_transition", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 29. add_audio(name, asset_id='', role='BGM', start=0.0, duration=0.0, volume=0.8)
bool fpy_add_audio(int argc, py_StackRef argv) {
    std::string name, assetId, role;
    double start = 0.0, duration = 0.0, volume = 0.8;
    if (!readStrArg(py_arg(0), name, "Audio")) return false;
    if (!readStrArg(py_arg(1), assetId, "")) return false;
    if (!readStrArg(py_arg(2), role, "BGM")) return false;
    if (!readFloatArg(py_arg(3), start, 0.0)) return false;
    if (!readFloatArg(py_arg(4), duration, 0.0)) return false;
    if (!readFloatArg(py_arg(5), volume, 0.8)) return false;
    std::string body = kvStr("name", name) + "," + kvStr("asset_id", assetId) + "," + kvStr("role", role) + "," +
        kvNum("start", start) + "," + kvNum("duration", duration) + "," + kvNum("volume", volume);
    if (!pushOp("add_audio", body)) return false;
    py_newstr(py_retval(), name.c_str());
    return true;
}

// 30. set_audio_ducking(enabled=True, bgm_duck_volume=0.25)
bool fpy_set_audio_ducking(int argc, py_StackRef argv) {
    bool enabled = true;
    double vol = 0.25;
    if (!readBoolArg(py_arg(0), enabled, true)) return false;
    if (!readFloatArg(py_arg(1), vol, 0.25)) return false;
    std::string body = kvBool("enabled", enabled) + "," + kvNum("bgm_duck_volume", vol);
    if (!pushOp("set_audio_ducking", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 31. get_scene_summary()
bool fpy_get_scene_summary(int argc, py_StackRef argv) {
    const std::string& summary = g_ctx ? g_ctx->sceneSummary : "";
    py_newstr(py_retval(), summary.c_str());
    return true;
}

// 32. list_characters()
bool fpy_list_characters(int argc, py_StackRef argv) {
    const std::string& csv = g_ctx ? g_ctx->characterListCsv : "";
    py_newstr(py_retval(), csv.c_str());
    return true;
}

// 33. set_world(biome='VILLAGE_COURTYARD', time_of_day=16.5, seed=42, clouds=0.55, god_rays=0.5, wind=0.5, foreground=True)
bool fpy_set_world(int argc, py_StackRef argv) {
    std::string biome;
    double timeOfDay = 16.5, clouds = 0.55, godRays = 0.5, wind = 0.5;
    int64_t seed = 42;
    bool foreground = true;
    if (!readStrArg(py_arg(0), biome, "VILLAGE_COURTYARD")) return false;
    if (!readFloatArg(py_arg(1), timeOfDay, 16.5)) return false;
    if (!readIntArg(py_arg(2), seed, 42)) return false;
    if (!readFloatArg(py_arg(3), clouds, 0.55)) return false;
    if (!readFloatArg(py_arg(4), godRays, 0.5)) return false;
    if (!readFloatArg(py_arg(5), wind, 0.5)) return false;
    if (!readBoolArg(py_arg(6), foreground, true)) return false;
    std::string body = kvStr("biome", biome) + "," + kvNum("time_of_day", timeOfDay) + "," +
        kvInt("seed", seed) + "," + kvNum("clouds", clouds) + "," +
        kvNum("god_rays", godRays) + "," + kvNum("wind", wind) + "," +
        kvBool("foreground", foreground);
    if (!pushOp("set_world", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 34. set_world_anim(scroll='NONE', scroll_speed=0.35, motion_speed=1.0, timelapse=False, end_hour=21.5, drift_zoom=0.0)
bool fpy_set_world_anim(int argc, py_StackRef argv) {
    std::string scroll;
    double scrollSpeed = 0.35, motionSpeed = 1.0, endHour = 21.5, driftZoom = 0.0;
    bool timelapse = false;
    if (!readStrArg(py_arg(0), scroll, "NONE")) return false;
    if (!readFloatArg(py_arg(1), scrollSpeed, 0.35)) return false;
    if (!readFloatArg(py_arg(2), motionSpeed, 1.0)) return false;
    if (!readBoolArg(py_arg(3), timelapse, false)) return false;
    if (!readFloatArg(py_arg(4), endHour, 21.5)) return false;
    if (!readFloatArg(py_arg(5), driftZoom, 0.0)) return false;
    std::string body = kvStr("scroll", scroll) + "," + kvNum("scroll_speed", scrollSpeed) + "," +
        kvNum("motion_speed", motionSpeed) + "," + kvBool("timelapse", timelapse) + "," +
        kvNum("end_hour", endHour) + "," + kvNum("drift_zoom", driftZoom);
    if (!pushOp("set_world_anim", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 35. attach_prop(target='', prop_type='SWORD', socket='RIGHT_HAND', scale=1.0, offset_x=0.0, offset_y=0.0, rotation=0.0, behind=False, start=0.0, end=-1.0)
bool fpy_attach_prop(int argc, py_StackRef argv) {
    std::string target, propType, socket;
    double scale = 1.0, offsetX = 0.0, offsetY = 0.0, rotation = 0.0, startS = 0.0, endS = -1.0;
    bool behind = false;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!readStrArg(py_arg(1), propType, "SWORD")) return false;
    if (!readStrArg(py_arg(2), socket, "RIGHT_HAND")) return false;
    if (!readFloatArg(py_arg(3), scale, 1.0)) return false;
    if (!readFloatArg(py_arg(4), offsetX, 0.0)) return false;
    if (!readFloatArg(py_arg(5), offsetY, 0.0)) return false;
    if (!readFloatArg(py_arg(6), rotation, 0.0)) return false;
    if (!readBoolArg(py_arg(7), behind, false)) return false;
    if (!readFloatArg(py_arg(8), startS, 0.0)) return false;
    if (!readFloatArg(py_arg(9), endS, -1.0)) return false;
    std::string body = kvStr("target", target) + "," + kvStr("prop_type", propType) + "," +
        kvStr("socket", socket) + "," + kvNum("scale", scale) + "," +
        kvNum("offset_x", offsetX) + "," + kvNum("offset_y", offsetY) + "," +
        kvNum("rotation", rotation) + "," + kvBool("behind", behind) + "," +
        kvNum("start", startS) + "," + kvNum("end", endS);
    if (!pushOp("attach_prop", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 36. set_cloth_physics(target='', enabled=True, wind=0.5, stiffness=0.5, gravity=0.8, flow=1.0)
bool fpy_set_cloth_physics(int argc, py_StackRef argv) {
    std::string target;
    bool enabled = true;
    double wind = 0.5, stiffness = 0.5, gravity = 0.8, flow = 1.0;
    if (!readStrArg(py_arg(0), target, "")) return false;
    if (!readBoolArg(py_arg(1), enabled, true)) return false;
    if (!readFloatArg(py_arg(2), wind, 0.5)) return false;
    if (!readFloatArg(py_arg(3), stiffness, 0.5)) return false;
    if (!readFloatArg(py_arg(4), gravity, 0.8)) return false;
    if (!readFloatArg(py_arg(5), flow, 1.0)) return false;
    std::string body = kvStr("target", target) + "," + kvBool("enabled", enabled) + "," +
        kvNum("wind", wind) + "," + kvNum("stiffness", stiffness) + "," +
        kvNum("gravity", gravity) + "," + kvNum("flow", flow);
    if (!pushOp("set_cloth_physics", body)) return false;
    py_newnone(py_retval());
    return true;
}

// 37. set_ambient_life(birds=4, butterflies=5, fish=3, animals=True, flag_wind=0.6)
bool fpy_set_ambient_life(int argc, py_StackRef argv) {
    double birds = 4.0, butterflies = 5.0, fish = 3.0, flagWind = 0.6;
    bool animals = true;
    if (!readFloatArg(py_arg(0), birds, 4.0)) return false;
    if (!readFloatArg(py_arg(1), butterflies, 5.0)) return false;
    if (!readFloatArg(py_arg(2), fish, 3.0)) return false;
    if (!readBoolArg(py_arg(3), animals, true)) return false;
    if (!readFloatArg(py_arg(4), flagWind, 0.6)) return false;
    std::string body = kvNum("birds", birds) + "," + kvNum("butterflies", butterflies) + "," +
        kvNum("fish", fish) + "," + kvBool("animals", animals) + "," +
        kvNum("flag_wind", flagWind);
    if (!pushOp("set_ambient_life", body)) return false;
    py_newnone(py_retval());
    return true;
}

std::string toLowerAscii(const std::string& input) {
    std::string out;
    out.reserve(input.size());
    for (unsigned char c : input) {
        if (c >= 'A' && c <= 'Z') {
            out.push_back(static_cast<char>(c - 'A' + 'a'));
        } else {
            out.push_back(static_cast<char>(c));
        }
    }
    return out;
}

// 38. list_animations(category='', query='')
bool fpy_list_animations(int argc, py_StackRef argv) {
    std::string categoryFilter;
    std::string queryFilter;
    if (!readStrArg(py_arg(0), categoryFilter, "")) return false;
    if (!readStrArg(py_arg(1), queryFilter, "")) return false;

    const std::string catLower = toLowerAscii(categoryFilter);
    const std::string queryLower = toLowerAscii(queryFilter);

    py_newlist(py_retval());
    if (!g_ctx || g_ctx->animationsCatalogCsv.empty()) {
        return true;
    }

    const std::string& csv = g_ctx->animationsCatalogCsv;
    size_t pos = 0;
    while (pos < csv.size()) {
        size_t nl = csv.find('\n', pos);
        if (nl == std::string::npos) nl = csv.size();
        std::string line = csv.substr(pos, nl - pos);
        if (!line.empty() && line.back() == '\r') line.pop_back();
        pos = nl + 1;
        if (line.empty()) continue;

        // Format: id|name|category|tags
        size_t p1 = line.find('|');
        std::string id = (p1 == std::string::npos) ? line : line.substr(0, p1);
        if (id.empty()) continue;

        std::string name;
        std::string category;
        std::string tags;
        if (p1 != std::string::npos) {
            size_t p2 = line.find('|', p1 + 1);
            if (p2 == std::string::npos) {
                name = line.substr(p1 + 1);
            } else {
                name = line.substr(p1 + 1, p2 - p1 - 1);
                size_t p3 = line.find('|', p2 + 1);
                if (p3 == std::string::npos) {
                    category = line.substr(p2 + 1);
                } else {
                    category = line.substr(p2 + 1, p3 - p2 - 1);
                    tags = line.substr(p3 + 1);
                }
            }
        }

        if (!catLower.empty() && catLower != "all") {
            const std::string lineCatLower = toLowerAscii(category);
            if (lineCatLower.find(catLower) == std::string::npos) {
                continue;
            }
        }

        if (!queryLower.empty()) {
            const std::string haystack = toLowerAscii(id + " " + name + " " + category + " " + tags);
            if (haystack.find(queryLower) == std::string::npos) {
                continue;
            }
        }

        py_ItemRef slot = py_list_emplace(py_retval());
        py_newstr(slot, id.c_str());
    }
    return true;
}

void bindFpyModule() {
    py_GlobalRef mod = py_newmodule("fpy");
    // PocketPy v2.2.0 rule:
    //  1) Every signature strictly < 244 chars, ZERO [] or {} default args.
    //  2) EVERY parameter has an explicit `=` default value so PocketPy places all args into
    //     decl->kwargs, allowing BOTH positional AND keyword calls seamlessly like Python 3!
    py_bind(mod, "set_project(name='Untitled 2D Film', ratio='16:9', fps=30)", fpy_set_project);
    py_bind(mod, "add_scene(name='Scene 1', duration=6.0, bg_top='#1A2438', bg_bottom='#2F4162', bg_asset='')", fpy_add_scene);
    py_bind(mod, "set_background(top_hex='#1A2438', bottom_hex='#2F4162', asset_id='')", fpy_set_background);
    py_bind(mod, "set_world(biome='VILLAGE_COURTYARD', time_of_day=16.5, seed=42, clouds=0.55, god_rays=0.5, wind=0.5, foreground=True)", fpy_set_world);
    py_bind(mod, "set_world_anim(scroll='NONE', scroll_speed=0.35, motion_speed=1.0, timelapse=False, end_hour=21.5, drift_zoom=0.0)", fpy_set_world_anim);
    py_bind(mod, "set_weather(style='NONE', intensity=0.6)", fpy_set_weather);
    py_bind(mod, "set_vfx(style='NONE', color_grade='NONE', chroma_key='NONE')", fpy_set_vfx);
    py_bind(mod, "add_character(name='Hero', x=0.5, y=0.65, scale=1.0, orientation='FRONT', preset='IDLE', expression='NEUTRAL', start=0.0, duration=0.0, character_id='')", fpy_add_character);
    py_bind(mod, "set_action(target='', preset='IDLE', expression='AUTO', orientation='', full_body_id='')", fpy_set_action);
    py_bind(mod, "talk(target='', text='', start=0.0, duration=2.5, expression='TALKING', orientation='', bubble_style='SPEECH', camera_shot='CLOSE_UP')", fpy_talk);
    py_bind(mod, "walk_to(target='', to_x=0.5, to_y=-1.0, start=0.0, duration=2.0, orientation='', preset='WALK')", fpy_walk_to);
    py_bind(mod, "set_orientation(target='', orientation='FRONT', flip_x=False)", fpy_set_orientation);
    py_bind(mod, "set_expression(target='', expression='NEUTRAL', mouth='', eye='', brow='')", fpy_set_expression);
    py_bind(mod, "set_hand_pose(target='', left='OPEN', right='OPEN')", fpy_set_hand_pose);
    py_bind(mod, "pose_ik(target='', head=0.0, torso=0.0, l_arm=0.0, l_forearm=0.0, r_arm=0.0, r_forearm=0.0, l_leg=0.0, r_leg=0.0)", fpy_pose_ik);
    py_bind(mod, "move(target='', x=0.5, y=0.65, scale=-1.0, rotation=0.0, opacity=-1.0)", fpy_move);
    py_bind(mod, "add_keyframe(target='', t=0.0, x=-1.0, y=-1.0, scale=-1.0, rotation=0.0, opacity=-1.0, easing='EASE_IN_OUT')", fpy_add_keyframe);
    py_bind(mod, "set_motion_path(target='', points_csv='', auto_orient=False)", fpy_set_motion_path);
    py_bind(mod, "add_prop(name='Prop', prop_type='TREE', x=0.5, y=0.65, scale=1.0, start=0.0, duration=0.0, sway=False)", fpy_add_prop);
    py_bind(mod, "attach_prop(target='', prop_type='SWORD', socket='RIGHT_HAND', scale=1.0, offset_x=0.0, offset_y=0.0, rotation=0.0, behind=False, start=0.0, end=-1.0)", fpy_attach_prop);
    py_bind(mod, "set_cloth_physics(target='', enabled=True, wind=0.5, stiffness=0.5, gravity=0.8, flow=1.0)", fpy_set_cloth_physics);
    py_bind(mod, "set_ambient_life(birds=4, butterflies=5, fish=3, animals=True, flag_wind=0.6)", fpy_set_ambient_life);
    py_bind(mod, "add_svg_asset(name='SvgProp', asset_type='PROP', svg_xml='', x=0.5, y=0.65, scale=1.0, start=0.0, duration=0.0)", fpy_add_svg_asset);
    py_bind(mod, "add_text(text='', x=0.5, y=0.86, start=0.0, duration=2.5, style='SUBTITLE', color='#FFFFFF', font_size=1.0)", fpy_add_text);
    py_bind(mod, "add_shape(name='Shape', kind='CIRCLE', x=0.5, y=0.5, scale=1.0, color='#38BDF8', start=0.0, duration=0.0)", fpy_add_shape);
    py_bind(mod, "set_layer_order(target='', z_index=0, visible=True, blend_mode='NORMAL')", fpy_set_layer_order);
    py_bind(mod, "duplicate_clip(target='', new_name='Copy', offset_x=0.1, offset_y=0.0)", fpy_duplicate_clip);
    py_bind(mod, "delete_clip(target='')", fpy_delete_clip);
    py_bind(mod, "set_camera(x=0.5, y=0.5, zoom=1.0, rotation=0.0)", fpy_set_camera);
    py_bind(mod, "add_camera_key(t=0.0, x=0.5, y=0.5, zoom=1.0, rotation=0.0, easing='EASE_IN_OUT')", fpy_add_camera_key);
    py_bind(mod, "add_camera_shot(start=0.0, duration=2.5, shot_type='MEDIUM', focus_target='', zoom=-1.0, pan_x=0.0, pan_y=0.0)", fpy_add_camera_shot);
    py_bind(mod, "set_camera_preset(preset='STATIC')", fpy_set_camera_preset);
    py_bind(mod, "set_transition(style='CROSSFADE', duration=0.5)", fpy_set_transition);
    py_bind(mod, "add_audio(name='Audio', asset_id='', role='BGM', start=0.0, duration=0.0, volume=0.8)", fpy_add_audio);
    py_bind(mod, "set_audio_ducking(enabled=True, bgm_duck_volume=0.25)", fpy_set_audio_ducking);
    py_bind(mod, "get_scene_summary()", fpy_get_scene_summary);
    py_bind(mod, "list_characters()", fpy_list_characters);
    py_bind(mod, "list_animations(category='', query='')", fpy_list_animations);
}

std::string buildResultJson(bool ok, const std::string& errorMsg, const ExecutionContext& ctx) {
    std::ostringstream oss;
    oss << "{\"ok\":" << (ok ? "true" : "false")
        << ",\"engine\":\"PocketPy " << PK_VERSION << "\""
        << ",\"opCount\":" << ctx.opCount
        << ",\"budgetExceeded\":" << (ctx.budgetExceeded ? "true" : "false")
        << ",\"stdout\":\"" << jsonEscape(ctx.stdoutLog) << "\""
        << ",\"error\":\"" << jsonEscape(errorMsg) << "\""
        << ",\"ops\":[";
    for (size_t i = 0; i < ctx.opsJson.size(); ++i) {
        if (i > 0) oss << ",";
        oss << ctx.opsJson[i];
    }
    oss << "]}";
    return oss.str();
}

} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_engine_NativePythonBridge_nativeGetVersion(JNIEnv* env, jobject /* thiz */) {
    std::string ver = std::string("PocketPy ") + PK_VERSION + " (MIT)";
    return env->NewStringUTF(ver.c_str());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_example_engine_NativePythonBridge_nativeGetBoundCommandCount(JNIEnv* /* env */, jobject /* thiz */) {
    return 38;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_engine_NativePythonBridge_nativeExecuteScript(
    JNIEnv* env,
    jobject /* thiz */,
    jstring jScript,
    jstring jSceneSummary,
    jstring jCharacterListCsv,
    jstring jAnimationsCatalogCsv
) {
    const char* rawScript = jScript ? env->GetStringUTFChars(jScript, nullptr) : "";
    const char* rawSummary = jSceneSummary ? env->GetStringUTFChars(jSceneSummary, nullptr) : "";
    const char* rawChars = jCharacterListCsv ? env->GetStringUTFChars(jCharacterListCsv, nullptr) : "";
    const char* rawAnims = jAnimationsCatalogCsv ? env->GetStringUTFChars(jAnimationsCatalogCsv, nullptr) : "";

    std::string script(rawScript ? rawScript : "");
    std::string summary(rawSummary ? rawSummary : "");
    std::string charsCsv(rawChars ? rawChars : "");
    std::string animsCsv(rawAnims ? rawAnims : "");

    if (jScript && rawScript) env->ReleaseStringUTFChars(jScript, rawScript);
    if (jSceneSummary && rawSummary) env->ReleaseStringUTFChars(jSceneSummary, rawSummary);
    if (jCharacterListCsv && rawChars) env->ReleaseStringUTFChars(jCharacterListCsv, rawChars);
    if (jAnimationsCatalogCsv && rawAnims) env->ReleaseStringUTFChars(jAnimationsCatalogCsv, rawAnims);

    std::lock_guard<std::mutex> lock(g_vm_mutex);

    if (!g_vm_initialized) {
        py_initialize();
        g_vm_initialized = true;
    }

    py_switchvm(0);
    py_resetvm();

    ExecutionContext ctx;
    ctx.sceneSummary = std::move(summary);
    ctx.characterListCsv = std::move(charsCsv);
    ctx.animationsCatalogCsv = std::move(animsCsv);
    g_ctx = &ctx;

    py_callbacks()->print = onPocketPyPrint;
    py_callbacks()->flush = onPocketPyFlush;

    bindFpyModule();

    // Pre-import fpy into __main__ and auto-populate live fpy.ANIMATIONS from studio catalog!
    py_exec("import fpy\nimport math\nfpy.ANIMATIONS = fpy.list_animations()\n", "<bootstrap>", EXEC_MODE, nullptr);

    // Auto-rewrite nested tuple unpacking in `for` loops (e.g. `for idx, (x, y) in enumerate(...):`)
    // into flat PocketPy-compatible unpacking while preserving strings, comments, and flat loops.
    const std::string compatScript = pk_compat::rewriteNestedTupleForLoops(script);

    py_watchdog_begin(kWatchdogTimeoutMs);
    bool ok = py_exec(compatScript.c_str(), "<framecraft_script.py>", EXEC_MODE, nullptr);
    py_watchdog_end();

    std::string errorMsg;
    if (!ok) {
        char* formatted = py_formatexc();
        if (formatted) {
            errorMsg = formatted;
            py_free(formatted);
        } else {
            errorMsg = "Python execution error";
        }
        py_clearexc(nullptr);
    }

    g_ctx = nullptr;

    std::string resultJson = buildResultJson(ok, errorMsg, ctx);
    return env->NewStringUTF(resultJson.c_str());
}
