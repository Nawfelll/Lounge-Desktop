/* Under the films, Moka cannot make up his mind: he weighs two posters, scratches his head, picks one, changes his mind. */
window.loungeEndMoka = (() => {
  const INK = "#09090d", FELT = "#f8cfdf", WELT = "#ec9eb9", CREAM = "#fff2e6";
  const SEAT = [
    "M8 28 C7 12 13 6 31 6 C49 6 56 10 56 27 C50 26 45 30 44 38 C37 37 26 37 20 38 C19 31 15 26 8 28 Z",
    "M20 20 C17 20 17 29 20 29 C23 29 23 20 20 20 Z",
    "M43 20 C40 20 40 29 43 29 C46 29 46 20 43 20 Z",
    "M28 27 C26 25 24 27 25 29 C29 34 35 34 38 29 C39 26 37 25 35 27 C34 29 30 29 28 27 Z"
  ];
  const PILLOW = "M3 42 C1 36 3 31 9 31 C15 30 17 36 17 42 C25 40 39 40 47 42 C47 34 51 30 56 31 C62 32 63 36 61 43 L59 51 Q58 55 54 55 Q32 57 10 55 Q5 55 4 50 Z";
  const MITTEN = "M-6 -3 Q-4 -8 2 -7 Q7 -7 8 -2 Q10 2 6 6 Q4 8 1 7 Q-2 8 -5 5 Q-8 3 -6 -3 Z";
  const THUMB = "M2 -1 C-1 -3 1 -7 5 -6 C9 -5 9 -1 5 1";
  const PALM = "M-6 2 C-9 -4 -8 -7 -5 -7 Q-3 -7 -2 -5 L-3 -12 Q-3 -16 0 -15 Q2 -15 2 -11 L3 -7 L5 -13 C6 -17 11 -15 10 -11 L8 -5 L11 -8 C14 -10 17 -6 14 -3 L9 3 Q7 7 0 7 Q-4 7 -6 2 Z";
  const BOOT = "M-7.7 -3 C-7.7 -9 -6.7 -12 -4.5 -12 Q-3 -11 0 -11.8 C4 -13 15.5 -11.3 14.3 -3 Q13.9 0 9.3 0 L-3.7 0 Q-7.9 0 -7.7 -3 Z";
  // Where he stands, between two films, on a stage of 1920 by 1080. His own drawing is smaller.
  const SPOTS = [1090, 1464], FLOOR = 1050, SIZE = 1.8, PACE = 175;

  const node = (parent, tag, attributes) => {
    const made = document.createElementNS("http://www.w3.org/2000/svg", tag);
    Object.entries(attributes || {}).forEach(([name, value]) => made.setAttribute(name, value));
    parent.append(made);
    return made;
  };
  const inked = (parent, d, fill, width = 2.4) =>
    node(parent, "path", { d, fill, stroke: INK, "stroke-width": width, "stroke-linejoin": "round" });
  const line = (parent, d, width, color = INK) =>
    node(parent, "path", { d, fill: "none", stroke: color, "stroke-width": width, "stroke-linecap": "round", "stroke-linejoin": "round" });
  const place = (element, transform) => element.setAttribute("transform", transform);
  const show = (element, opacity) => element.setAttribute("opacity", Math.max(0, Math.min(1, opacity)).toFixed(3));
  const step = (t, a, b) => { const x = Math.max(0, Math.min(1, (t - a) / (b - a))); return x * x * (3 - 2 * x); };
  const beat = (t, a, b, c) => step(t, a, b) - step(t, b, c);
  const mix = (a, b, f) => a + (b - a) * f;
  const n = value => value.toFixed(2);

  const moka = node(document.getElementById("endMoka"), "g");
  const shadow = node(moka, "ellipse", { rx: 34, ry: 3.6, fill: FELT, opacity: .13 });
  const legs = [-1, 1].map(side => {
    const leg = node(moka, "g");
    const boot = node(leg, "g");
    inked(boot, BOOT, CREAM);
    line(boot, "M-7 -2.8 H13.8", 1.25);
    line(boot, "M-5 -1.2 H11.6", 1.5, WELT);
    const outline = line(leg, "", 8.9), felt = line(leg, "", 5.9, FELT);
    leg.append(boot);
    return { side, boot, outline, felt };
  });
  const body = node(moka, "g");
  const chair = node(body, "g", { transform: "translate(-32 -56)" });
  inked(chair, SEAT[0], FELT, 2);
  const face = node(chair, "g");
  const eyes = [SEAT[1], SEAT[2]].map(d => node(face, "path", { d, fill: INK }));
  const joy = line(face, "M16.4 26 Q20 21 23.6 26 M39.4 26 Q43 21 46.6 26", 2.4);
  const smile = node(face, "path", { d: SEAT[3], fill: INK });
  const pout = line(face, "M27.5 32 Q32 28 36.5 32", 2.8);
  const wonder = line(face, "M27 30.5 Q29.5 27.8 32 30.5 T37 30.5", 2.6);
  inked(chair, PILLOW, FELT, 2.1);

  const cards = [-1, 1].map(() => {
    const card = node(moka, "g");
    node(card, "rect", { x: -13, y: -36, width: 26, height: 36, rx: 3, fill: CREAM, stroke: INK, "stroke-width": 1.5 });
    const image = node(card, "image", { x: -11.5, y: -34.5, width: 23, height: 33, preserveAspectRatio: "xMidYMid slice" });
    return { card, image };
  });
  const arms = [-1, 1].map(side => {
    const arm = node(moka, "g");
    const outline = line(arm, "", 8.7), felt = line(arm, "", 5.5, FELT);
    const hand = node(arm, "g");
    const fist = node(hand, "g"), open = node(hand, "g");
    inked(fist, MITTEN, CREAM);
    node(fist, "path", { d: THUMB, fill: CREAM, stroke: INK, "stroke-width": 1.35 });
    inked(open, PALM, CREAM);
    line(open, "M-4 -4 Q1 -4 2 1", 1.3);
    return { side, outline, felt, hand, fist, open };
  });
  const question = node(moka, "g");
  line(question, "M-5 -11 C-5 -19 7 -19 6 -11 C5.5 -7 0 -7 0 -2", 3.4, FELT);
  node(question, "circle", { cy: 4, r: 2.1, fill: FELT });
  const sparks = line(moka, "M-22 -10 L-27 -15 M0 -17 V-24 M22 -10 L27 -15", 3, FELT);

  // Every number glides to its value: no pose ever jumps to the next one.
  const now = {};
  let ease = 1;
  const soft = (name, value, speed = 1) =>
    (now[name] = name in now ? mix(now[name], value, Math.min(1, ease * speed)) : value);

  let ideas = [], act = null, spot = 0, x = SPOTS[0], lap = 0;
  let running = false, frame = 0, last = 0;

  // The two films he compares: those on each side of him.
  const pair = () => [spot, spot + 1];
  const shift = to => ({ kind: "walk", from: x, to: SPOTS[to], spot: to, time: Math.max(.01, Math.abs(SPOTS[to] - x) / PACE) });
  const weigh = () => ({ kind: "weigh", time: 3.7 });
  const nextAct = () => {
    const several = ideas.length > 2;
    if (ideas.length < 2) return { kind: "pick", film: 0, time: 4 };
    switch (act?.kind) {
      case "weigh": return spot === 0 || !several && lap++ % 2 === 0
        ? { kind: "think", time: 1.9 }
        : { kind: "pick", film: pair()[several ? lap++ % 2 : 0], time: 1.7 };
      case "think": return several ? shift(1 - spot) : weigh();
      case "pick": return { kind: "doubt", film: act.film, time: 1.3 };
      case "doubt": return several ? shift(1 - spot) : weigh();
      case "walk": return act.film == null ? weigh() : { kind: "pick", film: act.film, time: 2.8 };
      default: return weigh();
    }
  };
  const begin = made => { act = made; act.at = 0; };

  const draw = dt => {
    act.at += dt;
    while (act.at >= act.time) {
      const over = act.at - act.time;
      if (act.kind === "walk") { x = act.to; spot = act.spot; }
      begin(nextAct());
      act.at = over;
    }
    const t = act.at, kind = act.kind;
    const walking = kind === "walk", weighing = kind === "weigh", thinking = kind === "think";
    const picking = kind === "pick", doubting = kind === "doubt";
    const way = walking ? Math.sign(act.to - act.from) || 1 : 0;
    if (walking) x = mix(act.from, act.to, t / act.time);
    place(moka, `translate(${n(x)} ${FLOOR}) scale(${SIZE})`);

    // A foot on the ground stays where it is while he goes past it.
    const stride = 11, phase = x / SIZE / (4 * stride);
    const feet = legs.map((leg, i) => {
      const f = ((phase * (way || 1) + i / 2) % 1 + 1) % 1;
      const along = f < .5 ? mix(stride, -stride, f * 2) : mix(-stride, stride, step(f, .5, 1));
      return {
        x: soft("fx" + i, walking ? leg.side * 6 + way * along : leg.side * 13.5, walking ? 4 : 1),
        y: soft("fy" + i, walking && f > .5 ? -9 * Math.sin((f - .5) * 2 * Math.PI) : 0, walking ? 4 : 1),
      };
    });
    const scales = Math.sin(t * 2.6);
    const hop = picking ? 9 * Math.abs(Math.sin(Math.min(t, 1.1) / 1.1 * 2 * Math.PI)) * .8 : 0;
    const waddle = walking ? Math.abs(Math.sin(phase * 2 * Math.PI)) * 3 : 0;
    const lift = soft("lift", hop + waddle, 3);
    const lean = soft("lean", walking ? way * 5 + Math.sin(phase * 2 * Math.PI) * 3 : weighing ? scales * 7
      : thinking ? -6 : doubting ? Math.sin(t * 13) * 3 * (1 - step(t, .6, 1)) : 0);
    const seat = -31 - lift;
    legs.forEach((leg, i) => {
      const hx = leg.side * soft("hip", walking ? 9 : 13.4), foot = feet[i], fy = foot.y - (picking ? lift : 0);
      const d = `M${n(hx)} ${n(seat - 3)} Q${n(mix(hx, foot.x, .5) + (way || leg.side) * 2.5)} ${n((seat + fy - 9) / 2)} ${n(foot.x)} ${n(fy - 9)}`;
      leg.outline.setAttribute("d", d);
      leg.felt.setAttribute("d", d);
      place(leg.boot, `translate(${n(foot.x)} ${n(fy)}) scale(${way || leg.side} 1)`);
    });
    shadow.setAttribute("rx", n(34 - (picking ? lift : 0)));
    const breath = Math.sin(performance.now() / 420) * .01;
    place(body, `translate(0 ${n(seat)}) rotate(${n(lean)}) scale(${(1 - breath).toFixed(3)} ${(1 + breath).toFixed(3)})`);

    // He looks up at the film he leans to; walking, he looks where he goes.
    const held = picking || doubting ? (act.film === spot ? -1 : 1) : 0;
    const lookX = soft("lookX", walking ? way * 4.5 : weighing ? scales * -4.4 : thinking ? -2.5 : doubting ? Math.sin(t * 13) * 4 * (1 - step(t, .6, 1)) : held * 2);
    const lookY = soft("lookY", walking ? 0 : weighing ? -2.4 : thinking ? -3 : doubting ? 1 : -2.6);
    place(face, `translate(${n(lookX)} ${n(lookY)})`);
    const blink = beat((performance.now() / 1000) % 3.1, 2.8, 2.88, 2.98);
    const happy = picking && t > .15;
    eyes.forEach(eye => {
      place(eye, `translate(0 ${n(24.5 * .93 * blink)}) scale(1 ${(1 - .93 * blink).toFixed(3)})`);
      show(eye, happy ? 0 : 1);
    });
    show(joy, happy ? 1 : 0);
    show(pout, doubting ? 1 : 0);
    show(wonder, thinking || weighing ? 1 : 0);
    show(smile, picking || walking ? 1 : 0);

    // Hands: a pair of scales, then a finger in the hair, then the chosen poster on one side and a small fist in the air.
    const goals = arms.map(({ side }) => {
      if (weighing) return [side * 47, -49 + side * scales * 13, side * 74, true];
      if (thinking) return side > 0 ? [17 + Math.sin(t * 15) * 2.4, -81 + Math.sin(t * 15) * 1.5, -22, false] : [-34, -34, 10, false];
      if (picking) return side === held ? [side * 47, -48 - lift, side * 74, true] : [side * 33, -72 - lift + Math.sin(t * 16) * 4, side * -10, false];
      if (doubting) return [side * 40, mix(-60, -38, step(t, 0, .5)), side * 60, true];
      return [side * 34 + way * 9 * Math.sin(phase * 2 * Math.PI) * side, -38, side * 8, false];
    });
    const shoulder = -14 + seat;
    arms.forEach((arm, i) => {
      const [gx, gy, turn, open] = goals[i];
      const hx = soft("hx" + i, gx, 1.2), hy = soft("hy" + i, gy, 1.2), angle = soft("ha" + i, turn, 1.2);
      const sx = arm.side * 26 + lean * .25;
      const d = `M${n(sx)} ${n(shoulder)} Q${n(mix(sx, hx, .5) + arm.side * 9)} ${n(mix(shoulder, hy, .5) + 7)} ${n(hx)} ${n(hy)}`;
      arm.outline.setAttribute("d", d);
      arm.felt.setAttribute("d", d);
      place(arm.hand, `translate(${n(hx)} ${n(hy)}) rotate(${n(angle)}) scale(${arm.side} 1)`);
      show(arm.fist, open ? 0 : 1);
      show(arm.open, open ? 1 : 0);

      // The poster in this hand. The chosen one gets bigger.
      const film = pair()[i], chosen = (picking || doubting) && act.film === film;
      const size = soft("cs" + i, !ideas[film] || walking || thinking ? 0 : weighing ? step(t, .1, .4) : chosen ? (picking ? 1.38 : 1 - step(t, .75, 1.15)) : 0, 1.6);
      const cx = soft("cx" + i, weighing || picking ? arm.side * 52 : arm.side * 45, 1.3);
      const cy = soft("cy" + i, gy - (doubting ? 5 : 4), 1.3);
      place(cards[i].card, `translate(${n(cx)} ${n(cy)}) rotate(${n(weighing ? scales * 5 : 0)}) scale(${size.toFixed(3)})`);
      show(cards[i].card, size < .04 ? 0 : 1);
      const poster = ideas[film]?.poster || "";
      if (cards[i].src !== poster) {
        cards[i].src = poster;
        if (poster) cards[i].image.setAttribute("href", poster); else cards[i].image.removeAttribute("href");
      }
    });
    const asking = soft("ask", thinking ? step(t, .15, .5) : 0, 1.5);
    place(question, `translate(${n(-30)} ${n(-91 - 2 * Math.sin(t * 4))}) rotate(-10) scale(${asking.toFixed(3)})`);
    show(question, asking < .05 ? 0 : 1);
    const shine = picking ? beat(t, .15, .4, .95) : 0;
    place(sparks, `translate(${n(held * 52)} ${n(-94 - lift * .4)}) scale(${(.5 + .3 * shine).toFixed(3)})`);
    show(sparks, shine);
  };
  const tick = time => {
    if (!running) return;
    const dt = Math.min(.05, Math.max(0, (time - last) / 1000));
    last = time;
    ease = 1 - Math.exp(-dt * 11);
    draw(dt);
    frame = requestAnimationFrame(tick);
  };
  return {
    start(list) {
      cancelAnimationFrame(frame);
      ideas = list;
      Object.keys(now).forEach(name => delete now[name]);
      spot = 0; x = SPOTS[0]; lap = 0;
      begin(weigh());
      if (ideas.length < 2) begin(nextAct());
      running = !prefersReducedMotion;
      last = performance.now();
      ease = 1;
      // Without animations he keeps the two posters in his hands.
      if (running) { draw(0); frame = requestAnimationFrame(tick); } else draw(.8);
    },
    stop() { running = false; cancelAnimationFrame(frame); },
    /* The person chose a film: he runs to it and holds it up. */
    choose(film) {
      if (!running || !ideas[film] || ideas.length < 2) return;
      const to = film === 0 || ideas.length === 2 ? 0 : film === 2 ? 1 : spot;
      const go = shift(to);
      begin(go.time > .05 ? { ...go, film, time: go.time * .6 } : { kind: "pick", film, time: 2.8 });
      if (act.kind === "pick") { spot = to; x = SPOTS[to]; }
    },
  };
})();
