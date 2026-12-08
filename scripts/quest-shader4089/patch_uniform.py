"""Narrow LGPL MobileGlues source adaptation. Original source archive stays untouched."""
def patch_source(source):
    before='        if (glslCode.compare(scan_pos, 7, "uniform") == 0) {'
    after='''        // Match the GLSL keyword, never part of _uniform_instance_* or other identifiers.
        const auto identifier_char = [](unsigned char c) { return std::isalnum(c) || c == '_'; };
        if (glslCode.compare(scan_pos, 7, "uniform") == 0 &&
            (scan_pos == 0 || !identifier_char(static_cast<unsigned char>(glslCode[scan_pos - 1]))) &&
            (scan_pos + 7 >= length || !identifier_char(static_cast<unsigned char>(glslCode[scan_pos + 7])))) {'''
    assert source.count(before)==1,'Unreviewed MobileGlues source; refusing patch'
    source=source.replace(before,after)
    # Previously converted broken ESSL is persisted before the driver compiles it.
    # Keep existing cache data intact, but never reuse it with the repaired parser.
    key='                     "|" + std::to_string(essl_version);'
    assert source.count(key)==1,'Unreviewed shader cache key; refusing patch'
    return source.replace(key,key+'\n    sha256_string += "\\n//spudzware-uniform-token-v1";')

if __name__=='__main__':
    from pathlib import Path
    import sys
    p=Path(sys.argv[1]);p.write_text(patch_source(p.read_text(encoding='utf-8')),encoding='utf-8')
