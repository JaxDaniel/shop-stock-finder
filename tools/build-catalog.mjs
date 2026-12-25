// Rebuilds the bundled shop catalog from the OSRS Wiki's structured data.
// Usage: node tools/build-catalog.mjs   (writes src/main/resources/com/shopstockfinder/catalog.json)
import {mkdirSync, writeFileSync} from 'node:fs';
import {dirname, join} from 'node:path';
import {fileURLToPath} from 'node:url';

const API = 'https://oldschool.runescape.wiki/api.php';
const PAGE = 2000;

async function bucket(name, fields) {
  const rows = [];
  for (let offset = 0; ; offset += PAGE) {
    const query = `bucket('${name}').select(${fields.map(f => `'${f}'`).join(',')}).limit(${PAGE}).offset(${offset}).run()`;
    const url = `${API}?${new URLSearchParams({action: 'bucket', format: 'json', query})}`;
    const res = await fetch(url, {headers: {'User-Agent': 'shop-stock-finder catalog builder'}});
    if (!res.ok) throw new Error(`${name}: HTTP ${res.status}`);
    const body = await res.json();
    if (body.error) throw new Error(`${name}: ${body.error}`);
    rows.push(...body.bucket);
    if (body.bucket.length < PAGE) return rows;
  }
}

const plain = s => String(s ?? '')
  .replace(/\[\[(?:[^\]|]*\|)?([^\]]*)\]\]/g, '$1')
  .replace(/<br\s*\/?>/gi, ', ').replace(/<[^>]*>/g, '')
  .replace(/&#0?39;/g, "'").replace(/&amp;/g, '&').replace(/&nbsp;/g, ' ')
  .replace(/'{2,}/g, '').replace(/\s+/g, ' ').trim();
const number = s => {
  const n = Number(String(s ?? '').replace(/,/g, ''));
  return String(s ?? '').trim() !== '' && Number.isInteger(n) && n >= 0 ? n : null;
};

const [lines, infos, items] = [
  await bucket('storeline', ['sold_by', 'sold_item', 'store_stock', 'restock_time', 'store_currency', 'store_sell_price', 'store_sell_multiplier', 'store_delta']),
  await bucket('infobox_shop', ['page_name', 'shop_name', 'location', 'is_members_only']),
  await bucket('infobox_item', ['page_name', 'item_name', 'item_id', 'page_name_sub', 'default_version', 'value']),
];

// Item name -> id, preferring the page's default version when several share a name.
const ids = new Map();
const values = new Map();
for (const it of items) {
  const id = number([].concat(it.item_id ?? [])[0]);
  if (id === null) continue;
  if (number(it.value) !== null) values.set(id, number(it.value));
  const isDefault = it.default_version !== undefined && it.default_version !== false;
  for (const key of [it.page_name_sub, it.item_name, it.page_name]) {
    if (!key) continue;
    const k = plain(key).toLowerCase();
    if (!ids.has(k) || (isDefault && !ids.get(k).isDefault)) ids.set(k, {id, isDefault});
  }
}

const shops = new Map();
for (const info of infos) {
  const page = info.page_name;
  if (!shops.has(page)) shops.set(page, {name: plain(page), titles: new Set(), location: '', members: !!info.is_members_only, items: new Map()});
  const shop = shops.get(page);
  shop.titles.add(plain(info.shop_name || page));
  shop.location ||= plain(info.location);
}

const currencies = ['Coins'];
const itemNames = new Map();
const missing = new Set();
let unlinked = 0;
for (const line of lines) {
  const shop = shops.get(line.sold_by);
  if (!shop) { unlinked++; continue; }
  const name = plain(line.sold_item);
  const id = ids.get(name.toLowerCase())?.id;
  if (id === undefined) { missing.add(name); continue; }
  itemNames.set(id, itemNames.get(id) ?? name);
  const stock = number(line.store_stock);
  // Price per item is value * (multiplier + delta * missing stock) / 1000. Value is -1 when the price is unknown.
  const price = number(line.store_sell_price);
  const multiplier = number(line.store_sell_multiplier) || 1000;
  const delta = Math.round(Number(line.store_delta)) || 0;
  let value = values.get(id) ?? -1;
  // the wiki uses 10,000,000,000 as a stand-in for "no price"
  if (price === null || price > 2147483647) value = -1;
  else if (value < 0 || Math.max(1, Math.floor(value * multiplier / 1000)) !== price) value = Math.round(price * 1000 / multiplier);
  const currency = plain(line.store_currency) || 'Coins';
  if (!currencies.includes(currency)) currencies.push(currency);
  const next = [id, stock ?? -1, number(line.restock_time) ?? 0, value, multiplier, delta, currencies.indexOf(currency)];
  // A shop can list an item once per quest or diary tier; keep the smallest stock so estimates stay cautious.
  const prev = shop.items.get(id);
  if (!prev || (next[1] >= 0 && next[1] < prev[1])) shop.items.set(id, next);
}

// Players with 99 in the skill whose cape a shop sells get their own copy of the shop, and another once they also have a
// second 99. Stock is not shared between the copies, so each is listed as a shop of its own.
const CAPE_SKILLS = {Fletching: 'FLETCHING', Magic: 'MAGIC', Ranging: 'RANGED', Runecraft: 'RUNECRAFT', Thieving: 'THIEVING'};
function copies(shop) {
  const lines = [...shop.items.values()];
  const cape = lines.find(([id]) => itemNames.get(id).endsWith(' cape') && lines.some(([other]) => itemNames.get(other) === `${itemNames.get(id)}(t)`));
  if (!cape) return [{...shop, items: lines}];
  const name = itemNames.get(cape[0]);
  const trimmed = lines.find(([id]) => itemNames.get(id) === `${name}(t)`);
  const skill = CAPE_SKILLS[name.replace(/ cape$/, '')];
  if (!skill) throw new Error(`unknown skillcape: ${name}`);
  const shared = lines.filter(l => l !== cape && l !== trimmed);
  return [
    {...shop, items: shared, skill, copy: 'REGULAR'},
    {...shop, name: `${shop.name} (${name})`, items: [...shared, cape], skill, copy: 'CAPE'},
    {...shop, name: `${shop.name} (${name}(t))`, items: [...shared, trimmed], skill, copy: 'TRIMMED'},
  ];
}

const out = {
  source: 'Old School RuneScape Wiki (oldschool.runescape.wiki), CC BY-NC-SA 3.0',
  currencies,
  items: Object.fromEntries([...itemNames].sort((a, b) => a[0] - b[0])),
  shops: [...shops.values()].filter(s => s.items.size).flatMap(copies).map(s => ({
    name: s.name, titles: [...s.titles], location: s.location, members: s.members, skill: s.skill, copy: s.copy, items: s.items,
  })).sort((a, b) => a.name.localeCompare(b.name)),
};
const dest = join(dirname(fileURLToPath(import.meta.url)), '../src/main/resources/com/shopstockfinder/catalog.json');
mkdirSync(dirname(dest), {recursive: true});
writeFileSync(dest, JSON.stringify(out));
console.log({lines: lines.length, infos: infos.length, shops: out.shops.length, items: itemNames.size, unlinked, missing: missing.size});
console.log('no item id for:', [...missing].slice(0, 25).join(' | '));
