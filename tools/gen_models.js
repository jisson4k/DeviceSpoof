// 从 PIFS 公开指纹库导出的 tools/pifs.csv 中筛选、整理出 assets/models.json（DeviceSpoof v1.2.0）
// 用法：node tools/gen_models.js           生成 models.json
//       node tools/gen_models.js --preview 打印筛选结果
// 数据说明：
//   1) 所有 Build 字段均直接取自公开指纹库中真实设备的 JSON，未做改写；指纹库未提供的
//      board / hardware / display / bootloader 留空（应用只写入非空字段，不会覆盖成空串）。
//   2) 只保留指纹前缀与 brand/product/device 自洽、且非 lineage/GSI 等非原厂 ROM 的条目。
const fs = require('fs');
const path = require('path');

const CSV = path.join(__dirname, 'pifs.csv');
const OUT = path.join(__dirname, '..', 'app', 'src', 'main', 'assets', 'models.json');

function parseCsv(text) {
  if (text.charCodeAt(0) === 0xFEFF) text = text.slice(1);
  const rows = [];
  let row = [], cur = '', q = false;
  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    if (q) {
      if (ch === '"') { if (text[i + 1] === '"') { cur += '"'; i++; } else q = false; }
      else cur += ch;
    } else if (ch === '"') q = true;
    else if (ch === ',') { row.push(cur); cur = ''; }
    else if (ch === '\n' || ch === '\r') {
      if (ch === '\r' && text[i + 1] === '\n') i++;
      row.push(cur); cur = '';
      if (row.length > 1 || row[0] !== '') rows.push(row);
      row = [];
    } else cur += ch;
  }
  if (cur !== '' || row.length) { row.push(cur); rows.push(row); }
  const head = rows.shift();
  return rows.map(r => { const o = {}; head.forEach((h, i) => o[h.trim()] = (r[i] || '').trim()); return o; });
}

const rows = parseCsv(fs.readFileSync(CSV, 'utf8')).map(r => {
  const relMajor = parseInt(String(r.rel).split('.')[0], 10) || 0;
  return { ...r, brandU: r.brand.toUpperCase(), relMajor };
});

const JUNK_MODEL = /^(generic|msm|sdk|android|alps|full_|aosp|sphone|smart|unknown|qti|qualcomm|.*for arm64|.*for arm|.*_sprout$)/i;
const JUNK_DEVICE = /generic|gsi|vsoc|qssi|sdk_|emulator|goldfish|ranchu|lineage|treble|phh/i;
const JUNK_BRAND = /^(alps|android|mbx|amlogic|sprd|spreadtrum|tct|semc|verizon|metro|vodafone|qti|lmkj|apple|iphone|unknown|generic|mid|welcome|firefly|jty|yusu)/i;
const JUNK_FP = /lineage|phh|treble/i;

// 指纹必须与 brand/product/device 自洽，且为原厂 release-keys / 原厂 userdebug
const consistent = r => r.fp.startsWith(`${r.brand}/${r.product}/${r.device}:`)
  && !/^(alps|unknown|android)\//i.test(r.fp)
  && /:(user|userdebug)\/release-keys$/.test(r.fp);

const clean = rows.filter(r => r.fp && r.model && r.device
  && !JUNK_MODEL.test(r.model) && !JUNK_DEVICE.test(r.device) && !JUNK_BRAND.test(r.brand)
  && !JUNK_FP.test(r.fp) && consistent(r) && !/^(missi|song|kenzo)$/i.test(r.model) && r.relMajor >= 4 && r.relMajor <= 16);

function byScore(a, b) {
  return (b.relMajor - a.relMajor) || String(b.sp || '').localeCompare(String(a.sp || '')) || String(b.inc || '').localeCompare(String(a.inc || ''));
}

function pick(list, n, opts = {}) {
  const seenDev = new Set();
  const seenModel = new Set();
  const out = [];
  for (const r of list.slice().sort(byScore)) {
    if (opts.skip && opts.skip(r)) continue;
    const mk = r.model.toLowerCase();
    if (seenDev.has(r.device) || seenModel.has(mk)) continue;
    seenDev.add(r.device); seenModel.add(mk);
    out.push(r);
    if (out.length >= n) break;
  }
  return out;
}

const brandRows = (name) => clean.filter(r => r.brandU === name);

// 常见机型：型号代码 -> 市场名称（仅用于列表展示，不写入 Build 字段）
const DISPLAY_NAME = {
  'SM-A546S': 'Galaxy A54 5G', 'SM-A507FN': 'Galaxy A50s', 'SM-A202K': 'Galaxy A20e',
  'SM-M325F': 'Galaxy M32', 'SM-G975F': 'Galaxy S10+', 'SM-A525F': 'Galaxy A52',
  'SM-G9650': 'Galaxy S9+', 'SM-A715F': 'Galaxy A71', 'SM-J610G': 'Galaxy J6+',
  'SM-G988B': 'Galaxy S20 Ultra 5G',
  'M2002J9G': '小米10 青春版 5G', 'M2007J3SY': '小米10T 5G', 'M2007J3SC': '红米 K30S 至尊纪念版',
  'M2007J22C': '红米 Note 9 5G', 'M2006C3MG': '红米 9C', 'M2006C3LG': '红米 9A',
  'HD1917': '一加 7T Pro', 'HD1905': '一加 7T', 'BE2026': '一加 Nord N10 5G', 'EB2103': '一加 Nord CE 5G',
  'BE2015': '一加 Nord N100', 'BE2025': '一加 Nord N10 5G（T-Mobile）', 'GM1913': '一加 7 Pro',
  'GM1915': '一加 7 Pro 5G（T-Mobile）', 'GM1905': '一加 7',
  'G8441': 'Xperia XZ1 Compact', 'F8331': 'Xperia XZ', 'D5803': 'Xperia Z3 Compact', 'D6603': 'Xperia Z3',
  'D2302': 'Xperia M2 Aqua', 'C6802': 'Xperia Z Ultra', 'D6503': 'Xperia Z2', 'C6902': 'Xperia Z1', 'D2533': 'Xperia C3', 'D2502': 'Xperia C3 Dual',
  'LM-G910': 'LG Q92 5G', 'LM-F100': 'LG Wing', 'LG-H918': 'LG V20',
  'EML-L09': 'P20 Pro', 'ALP-L29': 'Mate 10 Pro', 'GRA-UL00': 'P8', 'H60-L04': '荣耀6',
  'H30-U01': '荣耀3C', 'GEM-703L': '荣耀X2', 'PLK': '荣耀7', 'JSN-L21': '荣耀8X', 'BLN-AL10': '荣耀6X',
  'Che2-L11': '荣耀4X', 'CAM-L21': 'Y5 II', 'HUAWEI': 'RIO-L01',
  'A574BL': 'Alcatel Pixi 4', 'Alcatel 5085C': 'Alcatel 1X（2019）'
};

const groups = [];
function addGroup(id, name, en, models) {
  if (!models.length) { console.error('!! 空分组', id); return; }
  groups.push({ id, name, en, models });
}

// ---- 三星 ----
addGroup('samsung', '三星', 'Samsung', pick(
  brandRows('SAMSUNG').filter(r => /^SM-[A-Z]\d{3}/.test(r.model) && !/^SM-(T|X|W|R|P|E)/.test(r.model)), 10,
  { skip: r => /Galaxy|Tab|watch|View|Book/i.test(r.model) }
));
// ---- Google ----
addGroup('google', 'Google', 'Google', pick(
  brandRows('GOOGLE').filter(r => /^(Pixel|Nexus) /.test(r.model) && !/Watch|Tablet|Fold|Nexus (7|9|10|Player)/i.test(r.model)), 9
));
// ---- 小米 ----
const miAll = brandRows('XIAOMI');
addGroup('xiaomi', '小米', 'Xiaomi', pick(
  miAll.filter(r => !/^(Redmi|POCO|Mi PAD|MI PAD|MiBOX|MI BOX|Kenzo)/i.test(r.model) && !/pad|box/i.test(r.model)), 9
));
// ---- 红米 ----
const redmiPool = [...miAll.filter(r => /^Redmi/i.test(r.model)), ...brandRows('REDMI')];
addGroup('redmi', '红米', 'Redmi', pick(redmiPool, 9));
// ---- 华为（含荣耀：早期荣耀机型 Build.BRAND 为 HONOR 或 HUAWEI，字段保持指纹原值） ----
const huaweiPool = [
  ...brandRows('HUAWEI').filter(r => !/^(Che2-L11|PLK$)/i.test(r.model) && !/MediaPad|generic/i.test(r.model)),
  ...brandRows('HONOR')
];
addGroup('huawei', '华为 / 荣耀', 'HUAWEI · HONOR', pick(huaweiPool, 12));
// ---- 金立 ----
addGroup('gionee', '金立', 'Gionee', pick(brandRows('GIONEE'), 8));
// ---- 一加 ----
addGroup('oneplus', '一加', 'OnePlus', pick(brandRows('ONEPLUS'), 9));
// ---- 魅族 ----
addGroup('meizu', '魅族', 'MEIZU', pick(brandRows('MEIZU').filter(r => !/^M9$/.test(r.model)), 9));
// ---- 中兴 ----
addGroup('zte', '中兴', 'ZTE', pick(brandRows('ZTE').filter(r => !/smart|share|racer|mooncake/i.test(r.model)), 9));
// ---- 努比亚 ----
addGroup('nubia', '努比亚', 'nubia', pick(brandRows('NUBIA'), 8));
// ---- 传音 Infinix ----
addGroup('infinix', '传音 Infinix', 'Infinix', pick(brandRows('INFINIX'), 8));
// ---- 摩托罗拉 ----
addGroup('motorola', '摩托罗拉', 'Motorola', pick(brandRows('MOTOROLA'), 10, { skip: r => /DROID|DVM/i.test(r.model) }));
// ---- 索尼 ----
addGroup('sony', '索尼', 'Sony', pick(
  brandRows('SONY').filter(r => !/^SGP\d/.test(r.model)), 9,
  { skip: r => /tablet|SGP/i.test(r.model + r.device) }
));
// ---- 华硕 ----
addGroup('asus', '华硕', 'ASUS', pick(
  brandRows('ASUS').filter(r => !/^P00/.test(r.model) && !/pad/i.test(r.model)), 9
));
// ---- 联想（仅手机，不含平板 TB-/YT-/YB） ----
addGroup('lenovo', '联想', 'Lenovo', pick(
  brandRows('LENOVO').filter(r => !/^(TB-|YT|YB|IdeaTab)/i.test(r.model) && !/^TB-|^YT|^YB/i.test(r.device)), 9
));
// ---- HTC ----
addGroup('htc', 'HTC', 'HTC', pick(brandRows('HTC'), 9));
// ---- LG ----
addGroup('lg', 'LG', 'LG', pick(brandRows('LGE'), 9));
// ---- TCL ----
addGroup('tcl', 'TCL', 'TCL', pick(brandRows('TCL'), 9));
// ---- 诺基亚 ----
addGroup('nokia', '诺基亚', 'Nokia', pick(brandRows('NOKIA').filter(r => /^Nokia /.test(r.model)), 8));
// ---- 酷派 ----
addGroup('coolpad', '酷派', 'Coolpad', pick(brandRows('COOLPAD'), 8));

// ---------- 输出 ----------
const out = {
  version: 1,
  source: 'TheFreeman193/PIFS 公开指纹库（真实设备 build 指纹，字段原样保留）',
  brands: groups.map(g => ({
    id: g.id, name: g.name, en: g.en,
    models: g.models.map(r => ({
      name: DISPLAY_NAME[r.model] || r.model,
      brand: r.brand, manufacturer: r.man, model: r.model, device: r.device, product: r.product,
      board: '', hardware: '', display: '', buildId: r.id || '', bootloader: '',
      release: String(r.rel || ''), fingerprint: r.fp
    }))
  }))
};

if (process.argv.includes('--preview')) {
  for (const g of out.brands) {
    console.log(`\n== ${g.name} (${g.en}) ${g.models.length}`);
    for (const m of g.models) console.log(`  ${m.name} | ${m.brand} | ${m.model} | dev=${m.device} | r${m.release} | ${m.fingerprint}`);
  }
  console.log('\nTOTAL', out.brands.length, 'brands', out.brands.reduce((s, g) => s + g.models.length, 0), 'models');
} else {
  fs.mkdirSync(path.dirname(OUT), { recursive: true });
  fs.writeFileSync(OUT, JSON.stringify(out, null, 1), 'utf8');
  console.log('written', OUT, out.brands.length, 'brands', out.brands.reduce((s, g) => s + g.models.length, 0), 'models');
}