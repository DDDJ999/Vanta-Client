# Test copies only: takes the newer NeoForge requirement out of the mods in run/mods, so they start in the older test game
import zipfile,re,glob,os,sys
for p in glob.glob('run/mods/*.jar'):
    z=zipfile.ZipFile(p); n='META-INF/neoforge.mods.toml'
    if n not in z.namelist(): continue
    s=z.read(n).decode('utf8','replace'); t=re.sub(r'(modId\s*=\s*"neoforge"(?:(?!\[\[).)*?versionRange\s*=\s*")[^"]*(")',r'\1[21,)\2',s,flags=re.S)
    if t==s and 'lootr' not in p: continue
    q=p+'.new'; o=zipfile.ZipFile(q,'w',zipfile.ZIP_DEFLATED)
    for i in z.infolist(): o.writestr(i, t if i.filename==n else z.read(i.filename).replace(b'"brushing.MixinBrushItem",',b'').replace(b'"brushing.MixinBrushItem"',b'') if i.filename.endswith('.mixins.json') else z.read(i.filename))
    o.close(); os.replace(q,p)
