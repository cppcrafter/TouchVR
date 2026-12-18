#!/usr/bin/env python3
"""Compile and link the actual Java renderer shader strings on Mesa EGL GLES 3."""
import ast
import ctypes as c
from ctypes.util import find_library
import os
from pathlib import Path
import re

os.environ.setdefault("EGL_PLATFORM", "surfaceless")
egl = c.CDLL(find_library("EGL") or "libEGL.so.1")
gl = c.CDLL(find_library("GLESv2") or "libGLESv2.so.2")
P, I, U, S = c.c_void_p, c.c_int, c.c_uint, c.c_char_p
IP = c.POINTER(I)

def api(lib, name, result, *args):
    f = getattr(lib, name)
    f.restype, f.argtypes = result, args
    return f

def arr(*values):
    return (I * len(values))(*values)

display = api(egl, "eglGetDisplay", P, P)(None)
major, minor = I(), I()
assert api(egl, "eglInitialize", U, P, IP, IP)(display, c.byref(major), c.byref(minor))
assert api(egl, "eglBindAPI", U, U)(0x30A0)
config, count = P(), I()
attrs = arr(0x3033, 1, 0x3040, 0x40, 0x3024, 8, 0x3023, 8, 0x3022, 8, 0x3038)
assert api(egl, "eglChooseConfig", U, P, IP, c.POINTER(P), I, IP)(
    display, attrs, c.byref(config), 1, c.byref(count)) and count.value
context = api(egl, "eglCreateContext", P, P, P, P, IP)(
    display, config, None, arr(0x3098, 3, 0x3038))
surface = api(egl, "eglCreatePbufferSurface", P, P, P, IP)(
    display, config, arr(0x3057, 16, 0x3056, 16, 0x3038))
assert context and surface
assert api(egl, "eglMakeCurrent", U, P, P, P, P)(display, surface, surface, context)
print(api(gl, "glGetString", S, U)(0x1F02).decode())

repo = Path(__file__).resolve().parent.parent
src = (repo / "app/src/main/java/ru/cardboard/hands/VRRenderer.java").read_text()
def shader_source(name):
    expr = re.search(r'static final String ' + name + r'\s*=\s*((?:"(?:\\.|[^"\\])*"\s*\+?\s*)+);', src)
    assert expr, name
    return ''.join(ast.literal_eval(x) for x in re.findall(r'"(?:\\.|[^"\\])*"', expr[1])).encode()

def compile_shader(name, kind):
    shader = api(gl, "glCreateShader", U, U)(kind)
    source = S(shader_source(name))
    api(gl, "glShaderSource", None, U, I, c.POINTER(S), IP)(
        shader, 1, c.byref(source), None)
    api(gl, "glCompileShader", None, U)(shader)
    status = I()
    api(gl, "glGetShaderiv", None, U, U, IP)(shader, 0x8B81, c.byref(status))
    if not status.value:
        log = c.create_string_buffer(8192)
        api(gl, "glGetShaderInfoLog", None, U, I, IP, P)(shader, len(log), None, log)
        raise RuntimeError(name + ": " + log.value.decode())
    print("PASS compile", name)
    return shader

for prefix in ("SOLID", "TEXT"):
    v = compile_shader(prefix + "_VERT", 0x8B31)
    f = compile_shader(prefix + "_FRAG", 0x8B30)
    program = api(gl, "glCreateProgram", U)()
    attach = api(gl, "glAttachShader", None, U, U)
    attach(program, v)
    attach(program, f)
    api(gl, "glLinkProgram", None, U)(program)
    status = I()
    api(gl, "glGetProgramiv", None, U, U, IP)(program, 0x8B82, c.byref(status))
    if not status.value:
        log = c.create_string_buffer(8192)
        api(gl, "glGetProgramInfoLog", None, U, I, IP, P)(program, len(log), None, log)
        raise RuntimeError(prefix + ": " + log.value.decode())
    print("PASS link", prefix)
