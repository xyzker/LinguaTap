/*
 * LinguaTap's page-side helper.
 *
 * It does three things, and nothing else:
 *   1. In Learn mode, a tap on ordinary text resolves the English word under
 *      the finger and hands it to the app through the LinguaTap bridge.
 *   2. A selection in Learn mode offers a small "Look up" pill for phrases.
 *   3. The tapped word is painted with a lightweight overlay made of <div>s;
 *      no page node is ever wrapped, moved or given a class.
 *
 * Links, buttons, form fields and contenteditable text are never claimed, so a
 * page keeps working normally while Learn mode is on.
 */
(function () {
  'use strict';

  /*
   * Some sites (X is one) ask for maximum-scale=1 and user-scalable=no, which
   * turns off both pinch zoom and WebView.zoomIn()/zoomOut(). A reader must be
   * able to enlarge the text, so the viewport meta is rewritten as soon as it
   * appears, and again whenever the helper is re-injected after a navigation.
   */
  (function relaxViewport() {
    function relax() {
      var meta = document.querySelector('meta[name="viewport"]');
      if (!meta) return false;
      var content = meta.getAttribute('content') || '';
      var next = content
        .replace(/user-scalable\s*=\s*(no|0)/ig, 'user-scalable=yes')
        .replace(/maximum-scale\s*=\s*[\d.]+/ig, 'maximum-scale=5.0');
      if (next !== content) meta.setAttribute('content', next);
      return true;
    }
    if (relax() || window.__linguatapViewportWatched) return;
    window.__linguatapViewportWatched = true;
    var observer = new MutationObserver(function () {
      if (relax()) observer.disconnect();
    });
    if (document.documentElement) {
      observer.observe(document.documentElement, { childList: true, subtree: true });
    }
    document.addEventListener('DOMContentLoaded', function () { relax(); observer.disconnect(); }, { once: true });
    window.addEventListener('load', function () { relax(); observer.disconnect(); }, { once: true });
    setTimeout(function () { relax(); observer.disconnect(); }, 3000);
  })();

  if (window.__linguatapInstalled) return;
  if (window.top !== window) return; // top document only: no iframe surprises
  window.__linguatapInstalled = true;

  var MAX_QUERY_CHARS = 80;
  var MAX_QUERY_WORDS = 10;

  // Latin letters plus the apostrophes and hyphens that belong inside words.
  var WORD_CHAR = /[A-Za-z\u00C0-\u024F\u1E00-\u1EFF'\u2019\u2011\-]/;
  var LETTER = /[A-Za-z\u00C0-\u024F\u1E00-\u1EFF]/;

  var learnMode = false;
  var marks = [];
  var pill = null;
  var pillSelection = null;
  var pillTimer = 0;

  function isEditable(el) {
    if (!el) return false;
    var tag = el.tagName ? el.tagName.toLowerCase() : '';
    return tag === 'input' || tag === 'textarea' || tag === 'select' ||
      tag === 'option' || el.isContentEditable === true;
  }

  function isPageChrome(el) {
    if (!el || !el.closest) return false;
    return !!el.closest(
      'a,button,input,textarea,select,option,label,summary,' +
      '[role="button"],[role="link"],[role="checkbox"],[role="tab"],' +
      '[contenteditable="true"],[data-linguatap-ui]'
    );
  }

  function collapseSpace(text) {
    return String(text || '').replace(/\s+/g, ' ').trim();
  }

  function clipQuery(text) {
    var clean = collapseSpace(text);
    if (!clean) return '';
    // Selection handles often include the punctuation around a phrase.
    clean = clean.replace(/^[^A-Za-z0-9\u00C0-\u024F\u1E00-\u1EFF]+/, '');
    clean = clean.replace(/[^A-Za-z0-9\u00C0-\u024F\u1E00-\u1EFF]+$/, '');
    if (!clean) return '';
    var words = clean.split(' ');
    if (words.length > MAX_QUERY_WORDS) words = words.slice(0, MAX_QUERY_WORDS);
    clean = words.join(' ');
    if (clean.length > MAX_QUERY_CHARS) clean = clean.slice(0, MAX_QUERY_CHARS);
    return clean;
  }

  // ---- The caret under a point --------------------------------------------

  function textFromNode(node, offset) {
    if (!node) return null;
    if (node.nodeType === 3) return { node: node, offset: offset || 0 };
    if (node.nodeType !== 1) return null;
    var child = node.childNodes && node.childNodes[offset];
    if (child) {
      if (child.nodeType === 3) return { node: child, offset: 0 };
      var first = firstText(child);
      if (first) return { node: first, offset: 0 };
    }
    var previous = node.childNodes && node.childNodes[Math.max(0, offset - 1)];
    if (previous) {
      if (previous.nodeType === 3) return { node: previous, offset: (previous.nodeValue || '').length };
      var last = lastText(previous);
      if (last) return { node: last, offset: (last.nodeValue || '').length };
    }
    return null;
  }

  function firstText(root) {
    var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null);
    var node;
    while ((node = walker.nextNode())) {
      if (node.nodeValue && node.nodeValue.length) return node;
    }
    return null;
  }

  function lastText(root) {
    var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null);
    var found = null;
    var node;
    while ((node = walker.nextNode())) {
      if (node.nodeValue && node.nodeValue.length) found = node;
    }
    return found;
  }

  function caretAt(x, y) {
    var position = null;
    if (document.caretPositionFromPoint) {
      try { position = document.caretPositionFromPoint(x, y); } catch (e) { position = null; }
      if (position) {
        var resolved = textFromNode(position.offsetNode, position.offset);
        if (resolved) return resolved;
      }
    }
    if (document.caretRangeFromPoint) {
      try { position = document.caretRangeFromPoint(x, y); } catch (e) { position = null; }
      if (position) {
        var fromRange = textFromNode(position.startContainer, position.startOffset);
        if (fromRange) return fromRange;
      }
    }
    return fromPoint(x, y);
  }

  /*
   * When the caret API lands on an element or on whitespace, look for the
   * nearest direct text child of the elements stacked under the finger. The
   * offset is found with a binary search on zero-width ranges, the method
   * used by deep-reading and re/read for the same problem.
   */
  function fromPoint(x, y) {
    if (!document.elementsFromPoint) return null;
    var elements = document.elementsFromPoint(x, y) || [];
    var limit = Math.min(elements.length, 8);
    for (var i = 0; i < limit; i++) {
      var el = elements[i];
      if (!el || !el.childNodes || isPageChrome(el)) continue;
      var best = null;
      var bestDistance = 1e9;
      for (var j = 0; j < el.childNodes.length; j++) {
        var child = el.childNodes[j];
        if (child.nodeType !== 3 || !child.nodeValue || !child.nodeValue.trim()) continue;
        var offset = textOffsetAtPoint(child, x, y);
        if (offset < 0) continue;
        var rect = characterRect(child, offset);
        if (!rect) continue;
        var dx = x < rect.left ? rect.left - x : (x > rect.right ? x - rect.right : 0);
        var dy = y < rect.top ? rect.top - y : (y > rect.bottom ? y - rect.bottom : 0);
        var distance = dx * dx + dy * dy;
        if (distance < bestDistance) {
          bestDistance = distance;
          best = { node: child, offset: offset };
        }
      }
      if (best) return best;
    }
    return null;
  }

  function characterRect(node, offset) {
    try {
      var range = document.createRange();
      range.setStart(node, Math.max(0, Math.min(offset, node.nodeValue.length)));
      range.setEnd(node, Math.max(0, Math.min(offset + 1, node.nodeValue.length)));
      var rect = range.getBoundingClientRect();
      return rect && (rect.width || rect.height) ? rect : null;
    } catch (e) {
      return null;
    }
  }

  function textOffsetAtPoint(node, x, y) {
    var length = node.nodeValue.length;
    if (!length) return -1;
    var low = 0;
    var high = length;
    var guard = 0;
    try {
      var range = document.createRange();
      while (high - low > 1 && guard++ < 40) {
        var mid = (low + high) >> 1;
        range.setStart(node, mid);
        range.setEnd(node, mid);
        var rect = range.getBoundingClientRect();
        if (rect.bottom < y) low = mid;
        else if (rect.top > y) high = mid;
        else if (rect.right < x) low = mid;
        else if (rect.left > x) high = mid;
        else {
          low = mid;
          break;
        }
      }
      var charRect = characterRect(node, low);
      if (!charRect) return -1;
      var marginX = 14;
      var marginY = 18;
      if (x < charRect.left - marginX || x > charRect.right + marginX) return -1;
      if (y < charRect.top - marginY || y > charRect.bottom + marginY) return -1;
      return low;
    } catch (e) {
      return -1;
    }
  }

  // ---- The word around a caret -------------------------------------------

  function wordAt(node, offset) {
    var text = node && node.nodeValue ? node.nodeValue : '';
    if (!text) return null;
    var length = text.length;
    if (offset < 0) offset = 0;
    if (offset > length) offset = length;

    var probe = offset;
    if (!(probe < length && WORD_CHAR.test(text.charAt(probe)))) probe = offset - 1;
    if (!(probe >= 0 && probe < length && WORD_CHAR.test(text.charAt(probe)))) {
      // Tapping a punctuation mark: try the whitespace-adjacent character.
      var nearby = [offset - 2, offset + 1, offset - 3, offset + 2];
      for (var k = 0; k < nearby.length; k++) {
        var candidate = nearby[k];
        if (candidate >= 0 && candidate < length && WORD_CHAR.test(text.charAt(candidate))) {
          probe = candidate;
          break;
        }
      }
    }
    if (!(probe >= 0 && probe < length && WORD_CHAR.test(text.charAt(probe)))) return null;

    var start = probe;
    var end = probe + 1;
    while (start > 0 && WORD_CHAR.test(text.charAt(start - 1))) start--;
    while (end < length && WORD_CHAR.test(text.charAt(end))) end++;

    // Hyphens and apostrophes at the edges belong to punctuation, not the word.
    while (start < end && /['\u2019\u2011\-]/.test(text.charAt(start))) start++;
    while (end > start && /['\u2019\u2011\-]/.test(text.charAt(end - 1))) end--;
    if (end <= start) return null;

    var word = text.slice(start, end);
    if (word.length > 60 || !LETTER.test(word)) return null;
    return { node: node, start: start, end: end, word: word };
  }

  /** How far a tap may land outside a word's own box and still count as that word. */
  var WORD_TAP_SLOP = 5;

  /** Every box the word is painted in; a word that wraps has more than one. */
  function wordClientRects(info) {
    var out = [];
    try {
      var range = document.createRange();
      range.setStart(info.node, info.start);
      range.setEnd(info.node, Math.min(info.end, (info.node.nodeValue || '').length));
      var rects = range.getClientRects();
      for (var i = 0; i < rects.length; i++) {
        if (rects[i].width || rects[i].height) out.push(rects[i]);
      }
    } catch (e) { /* no rects */ }
    return out;
  }

  /*
   * A tap on blank space belongs to the page, not to Learn mode.
   *
   * A line box spans the whole text column, so the caret API snaps a tap far to
   * the right of a short line's last glyph onto that line's final word (30px out
   * is normal). Claiming those taps swallowed the page's own click: a post that
   * opens when its blank space is tapped would not open in Learn mode. A lookup
   * therefore only happens when the finger is really on the word's own box.
   */
  function isOnWord(info, x, y) {
    var rects = wordClientRects(info);
    for (var i = 0; i < rects.length; i++) {
      var rect = rects[i];
      if (x >= rect.left - WORD_TAP_SLOP && x <= rect.right + WORD_TAP_SLOP &&
          y >= rect.top - WORD_TAP_SLOP && y <= rect.bottom + WORD_TAP_SLOP) {
        return true;
      }
    }
    return false;
  }

  // ---- The sentence around the word --------------------------------------

  var BLOCK_TAGS = /^(P|LI|TD|TH|DD|DT|BLOCKQUOTE|FIGCAPTION|ARTICLE|SECTION|DIV|H1|H2|H3|H4|H5|H6|PRE|MAIN|ASIDE|HEADER|FOOTER|ADDRESS)$/;
  var TERMINATOR = /[.!?\u3002\uFF01\uFF1F]+["'\u201D\u2019\u0029\u005D]*(?=\s|$)/g;
  var ABBREVIATIONS = /(?:^|[\s(\[])(?:Mr|Mrs|Ms|Dr|Prof|St|Jr|Sr|vs|etc|e\.g|i\.e|U\.S|U\.K|a\.m|p\.m)\.$/i;

  function blockContainer(node) {
    var el = node && node.parentElement;
    while (el && el !== document.body && el !== document.documentElement) {
      if (BLOCK_TAGS.test(el.tagName)) return el;
      el = el.parentElement;
    }
    return document.body || document.documentElement;
  }

  /** Decimals, "e.g." and the common titles do not end a sentence. */
  function isFalseBoundary(text, match) {
    if (match[0].charAt(0) !== '.') return false;
    var before = text.charAt(match.index - 1);
    var after = text.charAt(match.index + 1);
    if (/[0-9]/.test(before) && /[0-9]/.test(after)) return true; // 3.14
    if (/^\.[A-Za-z]\.$/.test(text.slice(match.index, match.index + 3))) return true; // e.g. / U.S.
    return ABBREVIATIONS.test(text.slice(Math.max(0, match.index - 12), match.index + 1));
  }

  function sentenceAround(info) {
    if (!info || !info.node) return '';
    var container = blockContainer(info.node);
    if (!container) return '';
    var walker = document.createTreeWalker(container, NodeFilter.SHOW_TEXT, null);
    var pieces = [];
    var total = 0;
    var start = -1;
    var end = -1;
    var node;
    while ((node = walker.nextNode())) {
      var text = node.nodeValue || '';
      if (!text) continue;
      if (node === info.node) {
        start = total + info.start;
        end = total + info.end;
      }
      pieces.push(text);
      total += text.length;
    }
    if (start < 0) return '';
    var joined = pieces.join('');
    if (!joined) return '';

    // A decimal point or a known abbreviation is not a sentence end.
    var sentenceStart = 0;
    var match;
    TERMINATOR.lastIndex = 0;
    while ((match = TERMINATOR.exec(joined)) !== null) {
      var terminator = match.index + match[0].length;
      if (terminator >= start) break;
      if (isFalseBoundary(joined, match)) continue;
      sentenceStart = terminator;
    }

    var sentenceEnd = joined.length;
    TERMINATOR.lastIndex = 0;
    while ((match = TERMINATOR.exec(joined)) !== null) {
      var after = match.index + match[0].length;
      if (after <= end) continue;
      if (isFalseBoundary(joined, match)) continue;
      sentenceEnd = after;
      break;
    }

    var sentence = joined.slice(sentenceStart, sentenceEnd);
    sentence = collapseSpace(sentence);
    if (!sentence || sentence.length < 2) return '';
    if (sentence.length > 320) {
      // Keep a readable window around the tapped word rather than a whole paragraph.
      var localStart = Math.max(0, start - sentenceStart - 120);
      var localEnd = Math.min(joined.length, end - sentenceStart + 120);
      sentence = collapseSpace(joined.slice(sentenceStart + localStart, sentenceStart + localEnd));
      if (sentence.length > 320) sentence = sentence.slice(0, 317) + '\u2026';
    }
    return sentence;
  }

  // ---- Paint and send -----------------------------------------------------

  function clearMarks() {
    for (var i = 0; i < marks.length; i++) {
      if (marks[i] && marks[i].parentNode) marks[i].parentNode.removeChild(marks[i]);
    }
    marks = [];
  }

  /*
   * Where an overlay's coordinates have to be written.
   *
   * A CSS `zoom` (the More menu's +/- buttons apply one to <html>, and some
   * pages zoom themselves) is a CSSOM trap: an overlay added inside the zoomed
   * subtree is drawn `zoom` times bigger than the numbers it is given, while
   * getBoundingClientRect reports either zoomed pixels (new WebViews) or plain
   * layout pixels (old ones). The old code copied the rect straight into
   * left/top/width, so the highlight was drawn zoom² away from its word.
   *
   * A probe in exactly the overlay's coordinate space measures the factor that
   * turns a measured rect into a usable offset, plus the scroll offset in that
   * same space, so a highlight stays on its word at any zoom on either kind of
   * WebView.
   */
  function overlaySpace() {
    try {
      var probe = document.createElement('div');
      probe.setAttribute('data-linguatap-ui', '');
      // Inline !important beats any page rule, so the probe really is 100px wide.
      probe.style.cssText =
        'position:absolute!important;left:0!important;top:0!important;' +
        'width:100px!important;height:1px!important;margin:0!important;' +
        'padding:0!important;border:0!important;zoom:1!important;' +
        'display:block!important;visibility:hidden!important;' +
        'pointer-events:none!important;';
      (document.documentElement || document.body).appendChild(probe);
      var box = probe.getBoundingClientRect();
      if (probe.parentNode) probe.parentNode.removeChild(probe);
      var scale = box.width > 0 ? box.width / 100 : 1;
      if (!isFinite(scale) || scale <= 0) scale = 1;
      return { scale: scale, scrollLeft: -box.left, scrollTop: -box.top };
    } catch (e) {
      return { scale: 1, scrollLeft: window.pageXOffset, scrollTop: window.pageYOffset };
    }
  }

  function paint(info) {
    clearMarks();
    try {
      var range = document.createRange();
      range.setStart(info.node, info.start);
      range.setEnd(info.node, info.end);
      var rects = range.getClientRects();
      var target = document.documentElement || document.body;
      var space = overlaySpace();
      for (var i = 0; i < rects.length; i++) {
        var rect = rects[i];
        if (rect.width < 1 || rect.height < 1) continue;
        var mark = document.createElement('div');
        mark.setAttribute('data-linguatap-ui', '');
        mark.style.cssText =
          'position:absolute;' +
          'left:' + ((rect.left + space.scrollLeft) / space.scale) + 'px;' +
          'top:' + ((rect.top + space.scrollTop) / space.scale) + 'px;' +
          'width:' + (rect.width / space.scale) + 'px;' +
          'height:' + (rect.height / space.scale) + 'px;' +
          'background:rgba(242,166,59,0.30);' +
          'border-bottom:' + (2 / space.scale) + 'px solid rgba(242,166,59,0.85);' +
          'border-radius:' + (3 / space.scale) + 'px;' +
          'pointer-events:none;' +
          'z-index:2147483645;';
        target.appendChild(mark);
        marks.push(mark);
      }
    } catch (e) {
      clearMarks();
    }
  }

  function rectOfRange(range) {
    try {
      var rects = range.getClientRects();
      if (rects && rects.length) {
        var first = rects[0];
        if (first && (first.width || first.height)) {
          return { left: first.left, top: first.top, right: first.right, bottom: first.bottom };
        }
      }
      var box = range.getBoundingClientRect();
      if (box && (box.width || box.height)) {
        return { left: box.left, top: box.top, right: box.right, bottom: box.bottom };
      }
    } catch (e) { /* no rect */ }
    return null;
  }

  function rectOfWord(info) {
    try {
      var range = document.createRange();
      range.setStart(info.node, info.start);
      range.setEnd(info.node, Math.min(info.end, (info.node.nodeValue || '').length));
      return rectOfRange(range);
    } catch (e) {
      return null;
    }
  }

  function send(info) {
    var payload = {
      word: clipQuery(info.word),
      sentence: sentenceAround(info),
      url: location.href,
      title: document.title || '',
      rect: info.rect || null,
      viewport: { width: window.innerWidth, height: window.innerHeight }
    };
    if (!payload.word) return;
    try {
      if (window.LinguaTap && typeof window.LinguaTap.onLookup === 'function') {
        window.LinguaTap.onLookup(JSON.stringify(payload));
      }
    } catch (e) {
      // The bridge is missing: leave the page alone.
    }
  }

  function lookup(info, x, y) {
    if (!info) return;
    info.rect =
      rectOfWord(info) ||
      (typeof x === 'number' && typeof y === 'number'
        ? { left: x, top: y, right: x + 1, bottom: y + 1 }
        : null);
    paint(info);
    send(info);
  }

  // ---- Taps ---------------------------------------------------------------

  function onDocumentClick(event) {
    if (!learnMode) return;
    if (event.defaultPrevented) return;
    if (event.button !== undefined && event.button !== 0) return;
    var target = event.target;
    if (!target || target.nodeType !== 1) return;
    if (isEditable(target) || isPageChrome(target)) return;
    if (window.getSelection && !window.getSelection().isCollapsed) return;

    var caret = caretAt(event.clientX, event.clientY);
    if (!caret) return;
    var info = wordAt(caret.node, caret.offset);
    if (!info) return;
    // Blank space around the text keeps the page's behavior: open the post, follow the row.
    if (!isOnWord(info, event.clientX, event.clientY)) return;

    event.preventDefault();
    event.stopPropagation();
    hidePill();
    lookup(info, event.clientX, event.clientY);
  }

  // ---- Phrase selection ---------------------------------------------------

  function isUiNode(node) {
    var el = node && (node.nodeType === 3 ? node.parentElement : node);
    return !!(el && el.closest && el.closest('[data-linguatap-ui]'));
  }

  function selectionInfo() {
    if (!learnMode) return null;
    var selection = window.getSelection();
    if (!selection || selection.isCollapsed || selection.rangeCount === 0) return null;
    var range = selection.getRangeAt(0);
    var text = clipQuery(selection.toString());
    if (!text || !LETTER.test(text)) return null;
    if (isUiNode(selection.anchorNode) || isUiNode(selection.focusNode)) return null;
    var anchorEl = selection.anchorNode && (selection.anchorNode.nodeType === 3
      ? selection.anchorNode.parentElement : selection.anchorNode);
    if (isEditable(anchorEl) || isPageChrome(anchorEl)) return null;
    return { text: text, range: range };
  }

  function hidePill() {
    if (pillTimer) {
      clearTimeout(pillTimer);
      pillTimer = 0;
    }
    if (pill && pill.parentNode) pill.parentNode.removeChild(pill);
    pill = null;
    pillSelection = null;
  }

  function positionPill(box) {
    if (!pill) return;
    // The pill lives inside the (possibly zoomed) root, so it counter-zooms itself back
    // to its own size on screen and keeps its offsets in the space the rect is measured
    // in; without that, a page at 200% drew a 192px-wide pill far from the selection.
    var space = overlaySpace();
    pill.style.zoom = String(1 / space.scale);
    var width = 96;
    var height = 38;
    var margin = 8;
    var left = box.left + box.width / 2 - width / 2;
    left = Math.max(margin, Math.min(left, window.innerWidth - width - margin));
    var top = box.bottom + 10;
    if (top + height > window.innerHeight - margin) top = box.top - height - 10;
    if (top < margin) top = margin;
    pill.style.left = left + 'px';
    pill.style.top = top + 'px';
  }

  function showPill(info) {
    if (!pill) {
      pill = document.createElement('button');
      pill.type = 'button';
      pill.setAttribute('data-linguatap-ui', '');
      pill.textContent = 'Look up';
      pill.style.cssText =
        'position:fixed;z-index:2147483647;width:96px;height:38px;' +
        'border:0;border-radius:19px;padding:0 14px;' +
        'background:#0f6d6a;color:#ffffff;' +
        'font:600 14px/38px -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;' +
        'letter-spacing:0.2px;box-shadow:0 4px 16px rgba(0,0,0,0.28);' +
        'cursor:pointer;-webkit-tap-highlight-color:transparent;' +
        'touch-action:manipulation;';
      var handled = 0;
      function activate(event) {
        if (event) {
          event.preventDefault();
          event.stopPropagation();
          if (event.stopImmediatePropagation) event.stopImmediatePropagation();
        }
        // pointerdown can arrive just before the tap collapses the selection, and
        // click can arrive just after; the snapshot makes either path safe.
        var now = Date.now();
        if (now - handled < 400) return;
        handled = now;
        var current = pillSelection;
        if (!current) {
          hidePill();
          return;
        }
        var info = { word: current.text, node: current.range.startContainer };
        try {
          info.start = current.range.startOffset;
          info.end = info.start + current.text.length;
        } catch (e) {
          info.start = 0;
          info.end = current.text.length;
        }
        info.rect = rectOfRange(current.range);
        hidePill();
        clearMarks();
        if (window.getSelection) {
          try { window.getSelection().removeAllRanges(); } catch (e) { /* noop */ }
        }
        send(info);
      }
      pill.addEventListener('pointerdown', activate, true);
      pill.addEventListener('mousedown', activate, true);
      pill.addEventListener('click', activate, true);
      document.documentElement.appendChild(pill);
    }
    pillSelection = info;
    pill.style.display = 'block';
    var box = info.range.getBoundingClientRect();
    pill.style.left = '8px';
    pill.style.top = '8px';
    positionPill(box);
  }

  function schedulePill() {
    if (!learnMode) {
      hidePill();
      return;
    }
    if (pillTimer) clearTimeout(pillTimer);
    // Do not remove an existing pill immediately: the same tap that collapses the
    // selection is often the tap that activates the pill. Let click fire first.
    pillTimer = setTimeout(function () {
      pillTimer = 0;
      var info = selectionInfo();
      if (!info) {
        hidePill();
        return;
      }
      if (pill && pillSelection && pillSelection.text === info.text) {
        pillSelection = info;
        positionPill(info.range.getBoundingClientRect());
        return;
      }
      hidePill();
      showPill(info);
    }, 180);
  }

  function onSelectionChange() {
    schedulePill();
  }

  // ---- Wiring -------------------------------------------------------------

  document.addEventListener('click', onDocumentClick, true);
  document.addEventListener('selectionchange', onSelectionChange);
  document.addEventListener('touchend', function () { setTimeout(schedulePill, 80); }, { passive: true });
  document.addEventListener('mouseup', function () { schedulePill(); });
  window.addEventListener('scroll', function () { hidePill(); }, { passive: true });
  window.addEventListener('pagehide', function () { hidePill(); clearMarks(); });
  window.addEventListener('resize', function () { hidePill(); }, { passive: true });


  // ---- Saved-word underlines ---------------------------------------------
  /*
   * Words in the vocabulary book are underlined on every page, the way saved
   * words are underlined in dual-sub-replay's subtitles. This uses the CSS
   * Custom Highlight API, so no page node is wrapped, moved or restyled; a
   * page's own DOM and event handlers stay untouched. Pages with an older
   * WebView that lacks CSS.highlights simply show no underline.
   */
  var SAVED_HIGHLIGHT = 'linguatap-saved-words';
  var savedWords = [];
  var savedRegex = null;
  var savedObserver = null;
  var savedScanTimer = 0;
  var savedStyleReady = false;
  var savedSupported = !!(window.CSS && CSS.highlights && typeof Highlight !== 'undefined');
  var MAX_SAVED_RANGES = 4000;

  function ensureSavedStyle() {
    if (savedStyleReady) return;
    var css = '::highlight(' + SAVED_HIGHLIGHT + '){' +
      'text-decoration:underline;' +
      'text-decoration-color:rgba(224,154,47,0.95);' +
      'text-decoration-thickness:2px;' +
      'text-underline-offset:2px;' +
      '}';
    try {
      if (typeof CSSStyleSheet !== 'undefined' && document.adoptedStyleSheets) {
        var sheet = new CSSStyleSheet();
        sheet.replaceSync(css);
        document.adoptedStyleSheets = document.adoptedStyleSheets.concat([sheet]);
        savedStyleReady = true;
        return;
      }
    } catch (e) { /* use a style element */ }
    try {
      var style = document.createElement('style');
      style.setAttribute('data-linguatap-ui', '');
      style.textContent = css;
      (document.head || document.documentElement).appendChild(style);
      savedStyleReady = true;
    } catch (e) { /* no stylesheet, no underline */ }
  }

  function buildSavedRegex() {
    if (!savedWords.length) return null;
    var alternatives = [];
    for (var i = 0; i < savedWords.length; i++) {
      var escaped = savedWords[i].replace(/[.*+?^${}()|[\]\\]/g, '\\$&').replace(/\s+/g, '\\s+');
      alternatives.push(escaped);
    }
    var body = '(' + alternatives.join('|') + ')';
    var boundary = "[A-Za-z0-9'\\u2019\\u2011-]";
    try {
      return new RegExp('(?<!' + boundary + ')' + body + '(?!' + boundary + ')', 'gi');
    } catch (e) {
      try {
        return new RegExp('\\b' + body + '\\b', 'gi');
      } catch (e2) {
        return null;
      }
    }
  }

  function clearSavedHighlight() {
    if (savedSupported) {
      try { CSS.highlights.delete(SAVED_HIGHLIGHT); } catch (e) { /* noop */ }
    }
  }

  function runSavedScan() {
    if (!savedSupported) return;
    if (!savedRegex || !savedWords.length) {
      clearSavedHighlight();
      return;
    }
    var root = document.body || document.documentElement;
    if (!root) return;
    var highlight = new Highlight();
    var count = 0;
    var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, {
      acceptNode: function (node) {
        if (!node.nodeValue || !node.nodeValue.trim()) return NodeFilter.FILTER_REJECT;
        var parent = node.parentElement;
        if (!parent) return NodeFilter.FILTER_REJECT;
        var tag = parent.tagName;
        if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'NOSCRIPT' ||
            tag === 'TEXTAREA' || tag === 'INPUT' || tag === 'SELECT' || tag === 'OPTION') {
          return NodeFilter.FILTER_REJECT;
        }
        if (parent.isContentEditable) return NodeFilter.FILTER_REJECT;
        if (parent.closest('[data-linguatap-ui]')) return NodeFilter.FILTER_REJECT;
        return NodeFilter.FILTER_ACCEPT;
      }
    });
    var node;
    while ((node = walker.nextNode()) && count < MAX_SAVED_RANGES) {
      var text = node.nodeValue;
      savedRegex.lastIndex = 0;
      var match;
      while ((match = savedRegex.exec(text)) !== null && count < MAX_SAVED_RANGES) {
        var start = match.index;
        var end = start + match[0].length;
        if (end > start) {
          try {
            var range = document.createRange();
            range.setStart(node, start);
            range.setEnd(node, end);
            highlight.add(range);
            count++;
          } catch (e) { /* skip this match */ }
        }
        if (savedRegex.lastIndex <= start) savedRegex.lastIndex = start + 1;
      }
    }
    try {
      if (count > 0) {
        CSS.highlights.set(SAVED_HIGHLIGHT, highlight);
      } else {
        CSS.highlights.delete(SAVED_HIGHLIGHT);
      }
    } catch (e) {
      // A page may have frozen the registry; leaving the old underline is harmless.
    }
  }

  function scheduleSavedScan(delay) {
    if (!savedSupported) return;
    if (savedScanTimer) clearTimeout(savedScanTimer);
    savedScanTimer = setTimeout(function () {
      savedScanTimer = 0;
      if (!document.body) {
        document.addEventListener('DOMContentLoaded', runSavedScan, { once: true });
        return;
      }
      if (window.requestIdleCallback) {
        window.requestIdleCallback(runSavedScan, { timeout: 800 });
      } else {
        runSavedScan();
      }
    }, delay || 250);
  }

  function observeSavedWords() {
    if (savedObserver || !document.body) return;
    savedObserver = new MutationObserver(function () {
      if (savedWords.length) scheduleSavedScan(350);
    });
    savedObserver.observe(document.body, { childList: true, subtree: true, characterData: true });
  }

  window.__linguatapSetSavedWords = function (words) {
    var source = Array.isArray(words) ? words : [];
    var seen = {};
    var cleaned = [];
    for (var i = 0; i < source.length && cleaned.length < 500; i++) {
      var word = collapseSpace(String(source[i] || ''));
      if (!word || !LETTER.test(word)) continue;
      var key = word.toLowerCase();
      if (seen[key]) continue;
      seen[key] = true;
      cleaned.push(word);
    }
    cleaned.sort(function (a, b) { return b.length - a.length; });
    savedWords = cleaned;
    savedRegex = buildSavedRegex();
    if (!savedSupported) return;
    ensureSavedStyle();
    observeSavedWords();
    scheduleSavedScan(savedWords.length ? 0 : 10);
  };

  window.__linguatapSetLearnMode = function (enabled) {
    learnMode = !!enabled;
    if (!learnMode) {
      hidePill();
      clearMarks();
    }
  };

  window.__linguatapClearHighlight = function () {
    clearMarks();
    hidePill();
  };

  window.__linguatapLookupSelection = function () {
    var info = selectionInfo();
    if (!info) return false;
    var wordInfo = { word: info.text, node: info.range.startContainer };
    try { wordInfo.start = info.range.startOffset; wordInfo.end = info.range.endOffset; } catch (e) { wordInfo.start = 0; wordInfo.end = 0; }
    hidePill();
    send(wordInfo);
    return true;
  };
})();
