"""On the build host: python3 android/tools/sync_icons.py --upstream TFT_Decision_Engine

Requires Pillow. Repeat with --check to audit the bundled bytes offline.
"""
import argparse
import hashlib
import io
import json
import re
import time
import urllib.error
import urllib.request
from collections import Counter
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

from PIL import Image

REVISION = 'fe4077e534ac75dbd1dad0268b6a5d2b6ea3b2b2'
CATALOG = 'data/packs/s19_2026-12-19T19-29-23+00-00_0af9f1/catalog.json'
STATIC = {
    'tft_assistant/assets/logo.png': '307875e0e51c41a9b3b1bfeb7b6944e477817ad8',
    'tft_assistant/assets/logo.ico': 'aa694b3466664f7ab9e54e61af99d28c5383f651',
    'docs/images/calibration_wizard.png': 'af01f162522af995a52782d120d256b36d1ed743',
    'docs/images/ingame_overlay.png': 'cf8358fe34e605b622de75bed5ca11932e36d2bb',
    'docs/images/main_window.png': '95e231ca265538084afec681544c28c68d86ddf4',
    'docs/images/s19_mechanics.png': 'b76d90cc38a37eaa73e90d7a7e6747c4eb4eb1a3',
}
MAIN = Path(__file__).resolve().parents[1] / 'app/src/main'
INDEX = MAIN / 'assets/icons/index.json'
LOGO = 'res/drawable-nodpi/tde_logo.png'
HEADERS = {'User-Agent': 'TFTDecisionEngine/0.1 (local desktop)', 'Accept': 'application/json'}


def pinned(root, path, expected):
    data = (root / path).read_bytes()
    blob = hashlib.sha1(f'blob {len(data)}\0'.encode() + data).hexdigest()
    if blob != expected:
        raise ValueError(f'{path}: expected {expected} at {REVISION}, got {blob}')
    return data


def sources(pack):
    version = pack['version']
    if not re.fullmatch(r'[0-9.]+', version):
        raise ValueError(version)
    entities = pack['entities']
    # data.Catalog injects these two non-craftable emblems before fetch_items.
    for key, name in [('DA_Manager19_Emblem', '经纪人纹章'), ('DA_GlitterBomb19_Emblem', '高能流行纹章')]:
        filename = key.lower() + '.png'
        entities['items'].setdefault(key, dict(name=name, image={'full': filename},
            cdn_url='https://cdn.metatft.com/file/metatft/items/' + filename))
    for kind in ('champion', 'item', 'trait', 'augment'):
        for key, entry in sorted(entities[kind + 's'].items()):
            image = entry['image']
            filename = image['icon' if kind == 'champion' else 'full']
            if not re.fullmatch(r'[A-Za-z0-9_.+-]+\.png', filename):
                raise ValueError(f'{key}: {filename}')
            encoded = urllib.request.quote(filename, safe='')
            url = f'https://ddragon.leagueoflegends.com/cdn/{version}/img/tft-{kind}/{encoded}'
            if kind == 'item' and entry.get('cdn_url'):
                url = entry['cdn_url']
                if url != 'https://cdn.metatft.com/file/metatft/items/' + filename:
                    raise ValueError(url)
            yield dict(kind=kind, id=key, name=entry['name'], source=url)


def validate(data, fmt='PNG', limit=512):
    with Image.open(io.BytesIO(data)) as image:
        if image.format != fmt or max(image.size) > limit:
            raise ValueError((image.format, image.size))
        image.verify()
    with Image.open(io.BytesIO(data)) as image:
        image.load()
        return dict(sha256=hashlib.sha256(data).hexdigest(), bytes=len(data),
                    width=image.width, height=image.height)


def download(url):
    headers = {} if '/tft-champion/' in url else HEADERS
    for attempt in range(3):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=15) as response:
                data = response.read(1_000_001)
            if len(data) > 1_000_000:
                raise ValueError('oversized icon')
            return data, validate(data)
        except urllib.error.HTTPError as error:
            if error.code < 500 or attempt == 2:
                raise
        except OSError:
            if attempt == 2:
                raise
        time.sleep(2 ** attempt)


def install(path, data, check):
    if path.exists() and path.read_bytes() == data:
        return
    if check:
        raise ValueError(f'Missing or incorrect: {path}')
    path.parent.mkdir(parents=True, exist_ok=True)
    temp = path.with_suffix('.tmp')
    temp.write_bytes(data)
    temp.replace(path)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--upstream', type=Path, default=Path('TFT_Decision_Engine'))
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    raw = pinned(args.upstream, CATALOG, 'a824a87d74505b41b0f9c41185ba1294afd3aecb')
    pack = json.loads(raw)
    entries = list(sources(pack))
    originals = []
    static_files = {}
    for path, blob in STATIC.items():
        data = pinned(args.upstream, path, blob)
        target = LOGO if path.endswith('logo.png') else 'assets/icons/originals/' + Path(path).name
        static_files[target] = data
        originals.append(dict(source=path, path=target, gitBlob=blob,
                              **validate(data, Path(path).suffix[1:].upper(), 16384)))

    urls = {row['source'] for row in entries}
    images = {}
    if args.check:
        current = json.loads(INDEX.read_bytes())
        for row in current['entries']:
            digest = row['sha256']
            if not re.fullmatch('[a-f0-9]{64}', digest):
                raise ValueError(digest)
            data = (INDEX.parent / (digest + '.png')).read_bytes()
            images[row['source']] = (data, validate(data))
    else:
        with ThreadPoolExecutor(max_workers=8) as pool:
            jobs = {pool.submit(download, url): url for url in sorted(urls)}
            for job in as_completed(jobs):
                try:
                    images[jobs[job]] = job.result()
                except (OSError, ValueError, SyntaxError) as error:
                    print(jobs[job], error, flush=True)
    missing = [r['kind'] + ':' + r['id'] for r in entries if r['source'] not in images]
    if missing:
        raise SystemExit(f'Missing {len(missing)}/{len(entries)}: {missing}')
    files = {}
    for row in entries:
        data, meta = images[row['source']]
        path = 'icons/' + meta['sha256'] + '.png'
        files[path] = data
        row.update(path=path, **meta)
    counts = Counter(r['kind'] for r in entries)
    result = dict(revision=REVISION, catalog=CATALOG, catalogSha256=hashlib.sha256(raw).hexdigest(),
                  version=pack['version'], counts=counts, unique=len(files), originals=originals, entries=entries)
    for path, data in files.items():
        install(MAIN / 'assets' / path, data, args.check)
    for path, data in static_files.items():
        install(MAIN / path, data, args.check)
    install(INDEX, (json.dumps(result, ensure_ascii=False, indent=2) + '\n').encode(), args.check)
    print(f'{dict(counts)}, {len(files)} unique icons, {len(originals)} originals, missing=0')


if __name__ == '__main__':
    main()
