const fs = require('fs');
const path = require('path');

const ROOT = 'D:\\Minecraft\\异界随行诗\\.minecraft\\versions\\otherworld_traveling_poems';
const KJS = path.join(ROOT, 'kubejs');
const OUT = 'D:\\Minecraft\\fast_mod\\fast-forge-1.20.1-47.4.0\\_ow_extract';

const captured = {};
global.registerDungeon = (name, data) => { captured[name] = data; };
global.registerDungeonRaw = (name, data) => { captured[name] = data; };

const files = [
  path.join(KJS, 'startup_scripts/Instance/1_50.js'),
  path.join(KJS, 'startup_scripts/Instance/arena.js'),
];
for (const f of files) {
  const src = fs.readFileSync(f, 'utf8');
  try {
    // eslint-disable-next-line no-eval
    (0, eval)(src);
  } catch (e) {
    console.error('eval fail', f, e.message);
  }
}

// lang
const langDir = path.join(KJS, 'assets');
const lang = {};
(function walk(d) {
  for (const ent of fs.readdirSync(d, { withFileTypes: true })) {
    const p = path.join(d, ent.name);
    if (ent.isDirectory()) walk(p);
    else if (ent.name === 'zh_cn.json') {
      try { Object.assign(lang, JSON.parse(fs.readFileSync(p, 'utf8'))); } catch (e) {}
    }
  }
})(langDir);

const out = Object.entries(captured).map(([name, d]) => {
  const cfg = d.config || {};
  const mobs = d.mobs || {};
  const waves = Object.keys(mobs).map(Number).sort((a, b) => a - b).map(w => ({
    wave: w,
    mobs: (mobs[w] || []).map(m => ({
      type: m.type,
      list: d.list || null,
      level: m.level,
      count: m.count,
      xp: m.xp,
      variant: m.variant || null,
      enderBonus: m.EnderBonus || null,
    })),
  }));
  const n = name.replace('fast', '');
  return {
    name,
    keyItem: cfg.keyItem,
    nameCn: lang[`item.fast.key${n}`] || null,
    instanceName: lang[`instance.${name}.name`] || null,
    time: cfg.time,
    totalWaves: cfg.totalWaves,
    waves,
    rewards: cfg.reward || [],
  };
});

fs.writeFileSync(path.join(OUT, 'dungeons.json'), JSON.stringify(out, null, 1), 'utf8');
console.log('dungeons:', out.length);
console.log(out.map(d => `${d.name}\t${d.nameCn}\t${d.totalWaves}波\t${d.time}s\t${d.waves.reduce((s,w)=>s+w.mobs.reduce((a,m)=>a+(m.count||0),0),0)}只`).join('\n'));