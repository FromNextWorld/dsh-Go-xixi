# SPDX-License-Identifier: AGPL-3.0-only
"""Windows GDI+ interoperability check. Fixed local fixtures from the pipe only."""
import base64, ctypes as c, json, sys
from contextlib import contextmanager

if not __debug__: raise RuntimeError('assertions required')
ptr, uint, wide = c.c_void_p, c.c_uint32, c.c_uint64
gd = c.WinDLL('gdiplus.dll', winmode=0x800)
stream = c.WinDLL('shlwapi.dll',winmode=0x800).SHCreateMemStream
stream.argtypes=[ptr,uint]
stream.restype=ptr

def check(code):
    if code != 0: raise ValueError('native call')

# The three COM methods used here are IUnknown.Release, ISequentialStream.Read
# and IStream.Seek. The stream is backed exclusively by system memory.
def invoke(obj,slot,*args):
    vtable=c.cast(obj,c.POINTER(c.POINTER(ptr)))[0]
    fn=c.WINFUNCTYPE(uint,ptr,*(type(v) for v in args))(vtable[slot])
    return fn(obj,*args)

@contextmanager
def memory(data=b''):
    obj=ptr(stream(data,len(data)))
    assert obj.value
    try: yield obj
    finally: invoke(obj,2)

def encoded(bitmap):
    # Explicit nonzero JFIF density. Add high-contrast colour edges to force FF 00
    # byte stuffing under the Windows encoder, unrelated to the test encoder's codes.
    check(gd.GdipBitmapSetResolution(bitmap,c.c_float(96),c.c_float(96)))
    for i in range(4096):
        x,y=i%64,i//64
        colour=0xff000000 | ((i*13%256)<<16) | ((x*y*37%256)<<8) | (i*97%256)
        check(gd.GdipBitmapSetPixel(bitmap,x,y,uint(colour)))
    with memory() as out:
        clsid=bytes.fromhex('01f47c55041ad3119a730000f81ef32e')
        check(gd.GdipSaveImageToStream(bitmap,out,clsid,None))
        size=wide()
        check(invoke(out,5,wide(0),uint(2),c.pointer(size)))
        assert 0<size.value<=40960
        check(invoke(out,5,wide(0),uint(0),ptr()))
        buf=c.create_string_buffer(size.value)
        count=uint()
        check(invoke(out,3,c.cast(buf,ptr),uint(size.value),c.pointer(count)))
        assert count.value==size.value
        return base64.b64encode(buf.raw).decode('ascii')

def validate(samples):
    info={}
    for key in ['a','b','small','progressive','max','over']:
        data=base64.b64decode(samples[key],validate=True)
        with memory(data) as obj:
            bitmap=ptr()
            check(gd.GdipLoadImageFromStream(obj,c.byref(bitmap)))
            try:
                w,h,pixel=uint(),uint(),uint()
                check(gd.GdipGetImageWidth(bitmap,c.byref(w)))
                check(gd.GdipGetImageHeight(bitmap,c.byref(h)))
                assert (w.value,h.value)==(504 if key=='small' else 512,288)
                sample=0
                for y in range(0,h.value,7):
                    for x in range(0,w.value,11):
                        check(gd.GdipBitmapGetPixel(bitmap,x,y,c.byref(pixel)))
                        sample+=pixel.value & 0xffffff
                info[key]=[w.value,h.value,sample]
                if key=='a': image=encoded(bitmap)
            finally: check(gd.GdipDisposeImage(bitmap))
    return dict(info=info,image=image)

def main():
    assert c.sizeof(ptr)==8
    token=ptr()
    config=(wide*3)(1,0,1<<32)  # GDI+ v1, default callback, no external codecs.
    check(gd.GdiplusStartup(c.byref(token),c.byref(config),None))
    try: sys.stdout.write(json.dumps(validate(json.load(sys.stdin))))
    finally: gd.GdiplusShutdown(token)

if __name__ == '__main__': main()
