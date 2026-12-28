/* The end of a film: the picture goes into a frame on the left, three films wait on the right. */
window.loungeEndIdeas = (() => {
  const el = id => document.getElementById(id);
  const screen = el("endIdeas"), stage = el("endStage"), frame = el("endFrame"), list = el("endList");
  let shown = false, selected = 0, listKey = "", clockTimer = 0, frameTimer = 0, sentFrame = "0,0,0,0";
  let position = 0, duration = 0;

  const sendFrame = margins => {
    const text = margins.map(v => (v ? Math.max(0, Math.min(.9, v)).toFixed(5) : 0)).join(",");
    if (text === sentFrame) return;
    sentFrame = text;
    send("videoFrame:" + text);
  };
  const fit = () => {
    if (!shown) return;
    const w = window.innerWidth, h = window.innerHeight;
    if (!w || !h) return;
    stage.style.setProperty("--fit", Math.min(w / 1920, h / 1080));
    const r = frame.getBoundingClientRect();
    sendFrame([r.left / w, r.top / h, 1 - r.right / w, 1 - r.bottom / h]);
  };
  const clock = () => {
    el("endClock").textContent = new Date().toLocaleTimeString("fr-FR", { hour: "2-digit", minute: "2-digit" });
  };
  const cards = () => Array.from(list.children);
  const choose = (index, focus = false) => {
    if (shown && index !== selected) loungeEndMoka.choose(index);
    selected = index;
    cards().forEach((card, i) => card.setAttribute("aria-pressed", String(i === index)));
    const idea = (state.endIdeas || [])[index];
    el("endPlay").setAttribute("aria-label", "Regarder " + (idea ? idea.name : ""));
    if (focus) cards()[index]?.focus({ preventScroll: true });
  };
  const play = () => send("playEndIdea", selected);
  const back = () => {
    send("dismissEndIdeas");
    focusShortcutRoot();
  };
  const fill = ideas => {
    const key = JSON.stringify(ideas);
    if (key === listKey) return;
    listKey = key;
    list.replaceChildren(...ideas.map((idea, index) => {
      const card = document.createElement("button");
      card.type = "button";
      card.className = "end-idea";
      const poster = document.createElement("span");
      poster.className = "end-poster";
      const image = document.createElement("img");
      image.alt = "";
      image.onerror = () => image.remove();
      image.src = idea.poster;
      poster.append(image);
      const name = document.createElement("span");
      name.className = "end-name";
      name.textContent = idea.name;
      const details = document.createElement("span");
      details.className = "end-details";
      details.textContent = idea.details;
      card.append(poster, name, details);
      card.onclick = () => choose(index);
      card.ondblclick = play;
      return card;
    }));
    choose(0);
  };
  const progress = (positionMs, durationMs) => {
    position = positionMs;
    duration = durationMs;
    if (!shown) return;
    const left = Math.max(0, duration - position);
    const over = duration > 0 && left < 1000;
    el("endTrack").style.width = (duration > 0 ? Math.min(100, position / duration * 100) : 0) + "%";
    const minutes = Math.round(left / 60000);
    el("endTime").textContent = over ? "Terminé" : (state.endIdeasInCredits ? "Générique · " : "") +
      (minutes < 1 ? "moins d’une minute" : minutes === 1 ? "1 min restante" : minutes + " min restantes");
    el("endLive").classList.toggle("still", over || !state.isPlaying);
    el("endLiveLabel").textContent = over ? "Film terminé" : state.isPlaying ? "En cours de lecture" : "En pause";
  };
  const render = allowed => {
    const ideas = Array.isArray(state.endIdeas) ? state.endIdeas : [];
    const show = Boolean(allowed && state.endIdeasVisible && ideas.length && !activeModal && !state.isInPip);
    if (show) {
      fill(ideas);
      el("endTitle").textContent = state.title || "";
      el("endBecause").textContent = state.title || "";
    }
    if (show !== shown) {
      shown = show;
      screen.hidden = !show;
      root.classList.toggle("end-ideas-open", show);
      window.clearInterval(clockTimer);
      window.clearTimeout(frameTimer);
      if (show) {
        choose(0);
        clock();
        loungeEndMoka.start(ideas);
        clockTimer = window.setInterval(clock, 10000);
        // The picture moves once the page has begun to cover it.
        frameTimer = window.setTimeout(fit, prefersReducedMotion ? 0 : 90);
      } else {
        loungeEndMoka.stop();
        sendFrame([0, 0, 0, 0]);
      }
    }
    progress(position, duration);
  };

  el("endBack").onclick = back;
  el("endPlay").onclick = play;
  frame.onclick = back;
  window.addEventListener("resize", fit);
  window.addEventListener("keydown", event => {
    if (!shown || activeModal || event.metaKey || event.ctrlKey || event.altKey) return;
    if (event.key === "Escape") {
      back();
    } else if (event.key === "ArrowLeft" || event.key === "ArrowRight") {
      const count = cards().length;
      choose((selected + (event.key === "ArrowRight" ? 1 : -1) + count) % count, true);
    } else if (event.key === "Enter" || event.key === " ") {
      const button = event.target.closest?.(".end-ideas button");
      // Space on the page itself still pauses the film.
      if (event.key === " " && !button) return;
      event.stopImmediatePropagation();
      if (button && !button.classList.contains("end-idea")) return;
      if (event.key === "Enter") {
        event.preventDefault();
        if (!event.repeat) play();
      }
      return;
    } else return;
    event.preventDefault();
    event.stopImmediatePropagation();
  }, true);
  // The player pauses when Space is released: not when it was pressed on one of these buttons.
  window.addEventListener("keyup", event => {
    if (shown && event.key === " " && event.target.closest?.(".end-ideas button")) event.stopImmediatePropagation();
  }, true);
  return { render, progress };
})();
