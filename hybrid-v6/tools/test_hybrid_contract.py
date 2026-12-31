from pathlib import Path
from html.parser import HTMLParser
import hashlib,json,re,unittest
BASE=Path(__file__).resolve().parents[1]
class IDs(HTMLParser):
    def __init__(self):
        super().__init__();self.ids=set();self.scripts=[]
    def handle_starttag(self,tag,attrs):
        a=dict(attrs)
        if 'id' in a:self.ids.add(a['id'])
        if tag=='script':self.scripts.append(a.get('src'))
class HybridContract(unittest.TestCase):
    def test_reference_hashes_and_runtime_assets(self):
        hashes=json.loads((BASE/'reference/source-hashes.json').read_text(encoding='utf8'))
        for n,expected in hashes.items():
            self.assertEqual(hashlib.sha256((BASE/'reference'/n).read_bytes()).hexdigest(),expected,n)
        for n in ['style.css','icon.svg','icon-192.png','icon-512.png','relay.ico']:
            self.assertEqual((BASE/'reference'/n).read_bytes(),(BASE/'frontend'/n).read_bytes(),n)
    def test_bridge_targets_exist_and_no_legacy_backend(self):
        p=IDs();p.feed((BASE/'frontend/index.html').read_text(encoding='utf8'))
        self.assertEqual(p.scripts,['hybrid.js'])
        js=(BASE/'frontend/hybrid.js').read_text(encoding='utf8')
        for i in re.findall(r"(?<![\w])(?:\$|on|hide|text)\('([\w-]+)'",js):
            self.assertIn(i,p.ids,i)
        self.assertNotIn('/api/',js)
        self.assertNotIn('new Audio(',js)
        rust=(BASE/'src-tauri/src/main.rs').read_text(encoding='utf8')
        for cmd in re.findall(r"invoke\('([\w-]+)'",js):
            self.assertRegex(rust,r'fn '+cmd+r'\(')
    def test_utf8_and_isolation(self):
        for p in BASE.rglob('*'):
            if p.is_file() and p.suffix in {'.rs','.toml','.js','.json','.css','.html','.py','.ps1','.md'} and 'target' not in p.parts:
                p.read_bytes().decode('utf8')
        s=(BASE/'src-tauri/src/persistence.rs').read_text(encoding='utf8')
        self.assertIn('RelayHybridAlpha',s)
        self.assertIn('SQLITE_OPEN_READ_ONLY',s)
if __name__=='__main__':unittest.main()
