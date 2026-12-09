import csv,sys,os,glob
a,b=sys.argv[1],sys.argv[2]
def load(root):
    out={}
    for p in glob.glob(f'{root}/rows-*/*/texts.tsv'):
        for r in csv.DictReader(open(p),delimiter='\t'):
            out[(r['lang'],int(r['sentence']))]=(r['intended'],r['final'])
    return out
A,B=load(a),load(b)
same=diff=0
for k in sorted(A):
    if k not in B: print('missing',k); continue
    if A[k][1]==B[k][1]: same+=1; continue
    diff+=1
    print(f'{k[0]}#{k[1]}\n  meant  : {A[k][0]}\n  develop: {A[k][1]}\n  branch : {B[k][1]}')
print('identical sentences',same,'changed',diff)
