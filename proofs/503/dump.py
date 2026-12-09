import struct,sys
def dump(data):
    out={}
    def rd(off,count,prefix):
        for _ in range(count):
            f=data[off];off+=1
            n=1
            if f&0x20: n=data[off];off+=1
            chars=struct.unpack_from(f"<{n}H",data,off);off+=2*n
            word=prefix+bytes(struct.pack(f"<{n}H",*chars)).decode('utf-16-le')
            if f&0x10:
                out[word]=struct.unpack_from("<H",data,off)[0];off+=2
            ps=(0,2,3,4)[f>>6]
            if ps:
                c=data[off];off+=1
                co=int.from_bytes(data[off:off+ps],'little');off+=ps
                rd(co,c,word)
    rd(32,data[20],"")
    return out
if __name__=="__main__":
    a=dump(open(sys.argv[1],'rb').read()); b=dump(open(sys.argv[2],'rb').read())
    print("before",len(a),"after",len(b))
    print("removed",sorted(set(a)-set(b)),"added",sorted(set(b)-set(a)))
    print("score changes",sum(1 for w in b if a.get(w)!=b[w]))
    for w in "yn xine ti een bern s to been is wine un yin".split(): print(w,a.get(w),b.get(w))
