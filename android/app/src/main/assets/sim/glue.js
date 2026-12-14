/* Glue between the native app and the IFL game engine (engine.js, MIT, (c) Soms-IFL).
   Runs inside QuickJS on Android (and under Node for tests). Load engine.js first, then this file.
   Both entry points take and return JSON strings so only plain data crosses the native boundary.
   Keep this file ES2019 (no ?. or ??): the embedded interpreter is older than the browsers the site targets. */
var window = (typeof globalThis !== 'undefined') ? globalThis : this;

/* simulate({home, away, seed, gid, playoff, out, venue, rosters, simVersion}) -> the whole game, play by play, with the broadcast timeline,
   the win probability after every play and the down-and-distance text, exactly as the website's viewer computes them.
   simVersion is the game's own simulation revision (Season 5 stores it per game; a missing value means the original rules, 1). */
function simulate(argsJson) {
  var a = JSON.parse(argsJson);
  var gopts = { playoff: !!a.playoff, rosters: a.rosters, out: a.out || [], venue: a.venue || undefined, simVersion: a.simVersion == null ? 1 : a.simVersion };
  var full = IFL.simulateGame(a.home, a.away, a.seed, gopts);
  var tl = IFL.timeline(full.events, IFL.stageOf({ gid: a.gid, playoff: !!a.playoff }));
  var g = new IFL.Game(a.home, a.away, Object.assign({ seed: a.seed }, gopts));
  var snap0 = g.snapshot(), wp0 = IFL.winProb(g), dd0 = '';
  try { dd0 = g.phase === 'play' ? g.dd() : ''; } catch (e) { dd0 = ''; }
  var evs = [];
  for (var i = 0; i < full.events.length; i++) {
    var ev = full.events[i];
    g.step();
    var dd = '';
    try { dd = g.phase === 'play' ? g.dd() : ''; } catch (e) { dd = ''; }
    evs.push({
      kind: ev.kind, text: ev.text, banner: ev.banner || null, tags: ev.tags || [], preText: ev.preText || '',
      qtr: ev.qtr, clockStart: ev.clockStart, snapClock: ev.snapClock,
      scoring: ev.scoring == null ? null : ev.scoring,
      flag: ev.flag ? { abs: ev.flag.abs, y: ev.flag.y == null ? 26.65 : ev.flag.y } : null,
      path: (ev.path || []).map(function (p) { return { x: p.x, y: p.y, m: p.m || '', h: p.h == null ? 0 : p.h }; }),
      pre: ev.pre, post: ev.post, dd: dd, wp: IFL.winProb(g)
    });
  }
  var teams = g.teams.map(function (t) { return { id: t.id, abbr: t.abbr, name: t.name, city: t.city, full: t.full, colors: t.colors }; });
  return JSON.stringify({ teams: teams, tl: tl, events: evs, snap0: snap0, wp0: wp0, dd0: dd0, score: full.score });
}

/* odds({teams, ratings, played, remaining, seeds, bracket, champion, sims}) -> per-team chance to make the playoffs, win their conference
   (Season 5 on) and reach and win the IFL Bowl. Monte Carlo over the unplayed games using the engine's pre-game win model.
   seeds: the playoff seeds once they are set, in the server's order (OFC 1-4 then RFC 1-4 from Season 5, or 1-4 before).
   bracket: playoff games that exist already, {gid, home, away, host, result: {hs, as}}. The rounds that don't exist yet are
   built the way the server builds them (postseason.js): 1v4 and 2v3 semifinals, conference title games, then the Bowl. */
function odds(inputJson) {
  var input = JSON.parse(inputJson);
  var WP = { k: 0.85, home: 4.25, sd: 19.5 };
  var R = input.ratings, N = input.sims || 1000;
  function gauss() { var u = 0, v = 0; while (!u) u = Math.random(); while (!v) v = Math.random(); return Math.sqrt(-2 * Math.log(u)) * Math.cos(2 * Math.PI * v); }
  function located(t) { return t && typeof t.x === 'number' && typeof t.z === 'number'; }
  function edge(h, a, host) {
    if (host === undefined || host === 'flat') return WP.home;
    if (host === null || host === 'neutral') return 0;
    var v = IFL.getTeam(host), H = IFL.getTeam(h), A = IFL.getTeam(a);
    if (!located(v) || !located(H) || !located(A)) return host === h ? WP.home : host === a ? -WP.home : 0;
    function adj(t) { return (host === t.id ? 1.5 : 0) - Math.min(2.5, Math.hypot(t.x - v.x, t.z - v.z) / 8000); }
    return WP.home * (adj(H) - adj(A)) / 2.6;
  }
  function rating(id) { return R[id] || { off: 70, def: 70 }; }
  function margin(h, a, host) { var H = rating(h), A = rating(a); return ((H.off - A.def) - (A.off - H.def)) * WP.k + edge(h, a, host); }
  function sample(h, a, host) { return margin(h, a, host) + WP.sd * gauss(); }
  var tally = {};
  input.teams.forEach(function (id) { tally[id] = { playoffs: 0, conf: 0, bowl: 0, champ: 0 }; });
  function bump(id, k) { if (!tally[id]) tally[id] = { playoffs: 0, conf: 0, bowl: 0, champ: 0 }; tally[id][k]++; }
  var base = input.played.map(function (g) { return { home: g.home, away: g.away, playoff: false, result: { score: [g.hs, g.as] } }; });
  var existing = {};
  (input.bracket || []).forEach(function (g) { existing[g.gid] = g; });
  function play(gid, home, away, host) {
    var g = existing[gid];
    if (g) { home = g.home; away = g.away; if (g.result) return g.result.hs > g.result.as ? home : away; host = g.host; }
    return sample(home, away, host) > 0 ? home : away;
  }
  var split = false;
  for (var i = 0; i < N; i++) {
    var seeds;
    if (input.seeds && input.seeds.length) seeds = input.seeds;
    else {
      var games = base.slice();
      for (var j = 0; j < input.remaining.length; j++) {
        var r = input.remaining[j], m = sample(r.home, r.away, r.host), mm = Math.round(m);
        if (mm === 0) mm = m > 0 ? 1 : -1;
        games.push({ home: r.home, away: r.away, playoff: false, result: { score: [Math.max(0, Math.round(22 + mm / 2)), Math.max(0, Math.round(22 - mm / 2))] } });
      }
      seeds = IFL.playoffSeeds(games).map(function (x) { return x.id; });
    }
    split = seeds.length === 8;
    seeds.forEach(function (id) { bump(id, 'playoffs'); });
    var groups = split ? ['OFC', 'RFC'] : [''];
    var finalists = groups.map(function (c, k) {
      var s = seeds.slice(4 * k, 4 * k + 4), pre = c ? 'P-' + c + '-' : 'P-';
      var w1 = play(pre + 'SF1', s[0], s[3], s[0]), w2 = play(pre + 'SF2', s[1], s[2], s[1]);
      if (!split) return [w1, w2];
      var pair = [w1, w2].sort(function (x, y) { return seeds.indexOf(x) - seeds.indexOf(y); });
      var champ = play('P-' + c + '-CC', pair[0], pair[1], pair[0]);
      bump(champ, 'conf');
      return [champ];
    });
    var fin = split ? [finalists[0][0], finalists[1][0]] : finalists[0].sort(function (x, y) { return seeds.indexOf(x) - seeds.indexOf(y); });
    var bowl = existing['P-F'];
    if (bowl) fin = [bowl.home, bowl.away];
    bump(fin[0], 'bowl'); bump(fin[1], 'bowl');
    bump(input.champion || play('P-F', fin[0], fin[1], null), 'champ');
  }
  var out = {};
  for (var id in tally) out[id] = { playoffs: tally[id].playoffs / N, conf: tally[id].conf / N, bowl: tally[id].bowl / N, champ: tally[id].champ / N };
  return JSON.stringify({ teams: out, sims: N, split: split });
}
