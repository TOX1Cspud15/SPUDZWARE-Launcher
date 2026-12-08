"""Record historical Vivecraft references from its official downloads table.
This is evidence of historical desktop builds, never Android/Quest compatibility.
"""
from pathlib import Path
from html.parser import HTMLParser
import urllib.request,json,hashlib,datetime
R=Path(__file__).resolve().parents[2];D=R/'Reports/version-support4083'
class Tables(HTMLParser):
 def __init__(self):super().__init__();self.tables=[];self.table=None;self.row=None;self.cell=None;self.links=None
 def handle_starttag(self,tag,attrs):
  if tag=='table':self.table=[]
  elif tag=='tr' and self.table is not None:self.row=[]
  elif tag in ['td','th'] and self.row is not None:self.cell='';self.links=[]
  elif tag=='a' and self.cell is not None:
   url=dict(attrs).get('href','')
   if url.startswith('https://github.com/'):self.links.append(url)
 def handle_data(self,data):
  if self.cell is not None:self.cell+=data
 def handle_endtag(self,tag):
  if tag in ['td','th'] and self.cell is not None:self.row.append({'text':self.cell.strip(),'links':self.links});self.cell=None
  elif tag=='tr' and self.row is not None:self.table.append(self.row);self.row=None
  elif tag=='table' and self.table is not None:self.tables.append(self.table);self.table=None
url='https://www.vivecraft.org/downloads/'
with urllib.request.urlopen(urllib.request.Request(url,headers={'User-Agent':'SPUDZWARE/4083 local historical metadata audit'}),timeout=30) as f:data=f.read(2*1024*1024)
(D/'upstream/vivecraft-history.html').write_bytes(data);parser=Tables();parser.feed(data.decode())
rows=[]
for table in parser.tables:
 header=next((row for row in table if row and row[0]['text']=='Minecraft Version'),None)
 if not header:continue
 for row in table:
  if not row or row[0]['text'] not in ['VR Client','Standalone VR/2D Client']:continue
  for i,cell in enumerate(row[1:],1):
   if i<len(header) and cell['links']:rows.append({'minecraftVersionLabel':header[i]['text'],'description':cell['text'],'sources':cell['links'],'standaloneQuestCompatible':False,'note':'Historical desktop/SteamVR implementation. No matching reviewed Android ARM64/OpenXR runtime established.'})
assert rows,'Official history table parsing changed; inspect manually'
(D/'HISTORICAL_VIVECRAFT.json').write_text(json.dumps({'source':url,'sourceSha256':hashlib.sha256(data).hexdigest(),'retrievedAtUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'entries':rows},indent=2))
print('Recorded',len(rows),'official historical desktop Vivecraft references; none promoted to Quest support')
