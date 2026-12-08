#!/usr/bin/env python3
"""Reproduce Quest startup's Android-ICU syntax failure on a host ICU library.
This is engine-level diagnostic evidence, not an Android/headset launch test.
The production placeholder expander no longer uses regular expressions.
"""
import argparse
import ctypes as c
import ctypes.util
import json
import re
from pathlib import Path

class ParseError(c.Structure):
    _fields_ = [('line', c.c_int32), ('offset', c.c_int32),
                ('preContext', c.c_uint16 * 16), ('postContext', c.c_uint16 * 16)]

def reproduce():
    name = ctypes.util.find_library('icui18n')
    if not name:
        raise RuntimeError('Host ICU i18n library required; no engine test was run.')
    lib = c.CDLL(name)
    version = re.search(r'(?:\.so\.|\.)(\d+)', name)
    suffix = '_' + version.group(1) if version else ''
    def symbol(name):
        try:
            return getattr(lib, name + suffix)
        except AttributeError:
            return getattr(lib, name)
    open_ = symbol('uregex_open')
    open_.argtypes = [c.POINTER(c.c_uint16), c.c_int32, c.c_uint32, c.POINTER(ParseError), c.POINTER(c.c_int32)]
    open_.restype = c.c_void_p
    close = symbol('uregex_close'); close.argtypes = [c.c_void_p]
    error_name = symbol('u_errorName'); error_name.argtypes = [c.c_int32]; error_name.restype = c.c_char_p
    rows = []
    for label, pattern in [('original', r'\$\{([^}]+)}'), ('escaped_reference', r'\$\{([^}]+)\}')]:
        data = pattern.encode('utf-16-le')
        chars = (c.c_uint16 * (len(data) // 2)).from_buffer_copy(data)
        error = c.c_int32(); parse = ParseError()
        compiled = open_(chars, len(chars), 0, c.byref(parse), c.byref(error))
        rows.append(dict(label=label, pattern=pattern, compiled=bool(compiled), status=error.value,
                         error=error_name(error).decode(), line=parse.line, offset=parse.offset))
        if compiled:
            close(compiled)
    assert rows[0]['error'] == 'U_REGEX_RULE_SYNTAX' and rows[0]['offset'] == 12 and not rows[0]['compiled'], rows
    assert rows[1]['compiled'] and rows[1]['status'] == 0, rows
    return dict(status='PASS', host_icu_library=name, cases=rows,
                production_fix='Literal placeholder scanning; no regex compiled by MinecraftMetadata.expand.',
                physical_device_test=False)

if __name__ == '__main__':
    args = argparse.ArgumentParser(); args.add_argument('--output', type=Path); opts = args.parse_args()
    result = json.dumps(reproduce(), indent=2) + '\n'
    if opts.output:
        opts.output.write_text(result)
    print(result, end='')
