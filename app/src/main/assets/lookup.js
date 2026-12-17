/*
 * LinguaTap's page-side helper.
 *
 * It does three things, and nothing else:
 *   1. In Learn mode, a tap on ordinary text resolves the English word under
 *      the finger and hands it to the app through the LinguaTap bridge.
 *   2. Selecting multiple words in Learn mode expands the selection to whole
 *      words and opens the lookup automatically (single words stay tap-triggered).
 *   3. The tapped word or selected phrase is painted with a lightweight overlay
 *      made of <div>s; no page node is ever wrapped, moved or given a class.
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
  // Wait for the selection handles to settle before opening the card on Android WebView,
  // which keeps firing selectionchange while a handle is dragged.
  var SELECTION_LOOKUP_DELAY_MS = 320;

  // Latin letters plus the apostrophes and hyphens that belong inside words.
  var WORD_CHAR = /[A-Za-z\u00C0-\u024F\u1E00-\u1EFF'\u2019\u2011\-]/;
  var LETTER = /[A-Za-z\u00C0-\u024F\u1E00-\u1EFF]/;

  var learnMode = false;
  var marks = [];
  var selectionTimer = 0;
  var lastSelectionLookup = null;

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

  /**
   * Expands a [start, end) slice of text to whole words when either edge falls inside a word.
   * Used to snap a drag selection before it is looked up.
   */
  function expandWordBoundaries(text, start, end) {
    var source = String(text == null ? '' : text);
    var length = source.length;
    var from = start == null ? 0 : Math.max(0, Math.min(length, start));
    var to = end == null ? from : Math.max(0, Math.min(length, end));
    if (to < from) {
      var swap = from;
      from = to;
      to = swap;
    }
    if (from < length && WORD_CHAR.test(source.charAt(from))) {
      while (from > 0 && WORD_CHAR.test(source.charAt(from - 1))) from -= 1;
    }
    if (to > 0 && WORD_CHAR.test(source.charAt(to - 1))) {
      while (to < length && WORD_CHAR.test(source.charAt(to))) to += 1;
    }
    return { start: from, end: to };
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

  // ---- The sentence around the word or selection --------------------------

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

  function sentenceFromJoined(joined, start, end) {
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

    var sentence = collapseSpace(joined.slice(sentenceStart, sentenceEnd));
    if (!sentence || sentence.length < 2) return '';
    if (sentence.length > 320) {
      // Keep a readable window around the word rather than a whole paragraph.
      var localStart = Math.max(0, start - sentenceStart - 120);
      var localEnd = Math.min(joined.length, end - sentenceStart + 120);
      sentence = collapseSpace(
        joined.slice(sentenceStart + localStart, sentenceStart + localEnd)
      );
      if (sentence.length > 320) sentence = sentence.slice(0, 317) + '\u2026';
    }
    return sentence;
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
    return sentenceFromJoined(pieces.join(''), start, end);
  }

  function sentenceAroundRange(range) {
    try {
      var block = blockContainer(range.startContainer);
      if (!block) return '';
      var walker = document.createTreeWalker(block, NodeFilter.SHOW_TEXT, null);
      var pieces = [];
      var node;
      var joinedLength = 0;
      while ((node = walker.nextNode())) {
        if (node.nodeValue) {
          pieces.push(node.nodeValue);
          joinedLength += node.nodeValue.length;
        }
      }
      var joined = pieces.join('');
      if (!joined) return '';

      var beforeStart = document.createRange();
      beforeStart.setStart(block, 0);
      beforeStart.setEnd(range.startContainer, range.startOffset);
      var start = Math.min(beforeStart.toString().length, joinedLength);

      var end;
      if (block.contains(range.endContainer)) {
        var beforeEnd = document.createRange();
        beforeEnd.setStart(block, 0);
        beforeEnd.setEnd(range.endContainer, range.endOffset);
        end = Math.min(beforeEnd.toString().length, joinedLength);
      } else {
        end = Math.min(joinedLength, start + range.toString().length);
      }
      if (end < start) end = start;
      return sentenceFromJoined(joined, start, end);
    } catch (e) {
      return '';
    }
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
      var range = info.range || document.createRange();
      if (!info.range) {
        range.setStart(info.node, info.start);
        range.setEnd(info.node, info.end);
      }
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
      sentence: info.range ? sentenceAroundRange(info.range) : sentenceAround(info),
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
    cancelSelectionLookup();
    lastSelectionLookup = null;
    lookup(info, event.clientX, event.clientY);
  }

  // ---- Phrase selection ---------------------------------------------------

  function isUiNode(node) {
    var el = node && (node.nodeType === 3 ? node.parentElement : node);
    return !!(el && el.closest && el.closest('[data-linguatap-ui]'));
  }

  function blockTextModel(block) {
    var walker = document.createTreeWalker(block, NodeFilter.SHOW_TEXT, null);
    var nodes = [];
    var pieces = [];
    var node;
    while ((node = walker.nextNode())) {
      var text = node.nodeValue || '';
      if (!text) continue;
      nodes.push(node);
      pieces.push(text);
    }
    return { block: block, nodes: nodes, joined: pieces.join('') };
  }

  function blockOffsetAt(model, container, offset) {
    try {
      var range = document.createRange();
      range.setStart(model.block, 0);
      range.setEnd(container, offset);
      return Math.min(model.joined.length, range.toString().length);
    } catch (e) {
      return -1;
    }
  }

  function blockPositionAt(model, offset) {
    var nodes = model.nodes;
    if (!nodes.length) return null;
    if (offset <= 0) return { node: nodes[0], offset: 0 };
    var total = 0;
    for (var i = 0; i < nodes.length; i++) {
      var length = (nodes[i].nodeValue || '').length;
      if (offset <= total + length) return { node: nodes[i], offset: offset - total };
      total += length;
    }
    var last = nodes[nodes.length - 1];
    return { node: last, offset: (last.nodeValue || '').length };
  }

  /** Pulls selection edges that fall inside a word out to the whole word. */
  function snapRangeToWords(range) {
    var before;
    try {
      before = range.toString();
    } catch (e) {
      return false;
    }
    var startBlock = blockContainer(range.startContainer);
    var endBlock = blockContainer(range.endContainer);
    if (!startBlock && !endBlock) return false;
    var changed = false;
    try {
      var startModel = startBlock ? blockTextModel(startBlock) : null;
      var endModel = endBlock
        ? endBlock === startBlock
          ? startModel
          : blockTextModel(endBlock)
        : null;
      var startOffset = startModel
        ? blockOffsetAt(startModel, range.startContainer, range.startOffset)
        : -1;
      var endOffset = endModel
        ? blockOffsetAt(endModel, range.endContainer, range.endOffset)
        : -1;
      if (startModel && endModel && startModel === endModel && startOffset >= 0 && endOffset >= 0) {
        var bounds = expandWordBoundaries(startModel.joined, startOffset, endOffset);
        if (bounds.start !== startOffset) {
          var startPos = blockPositionAt(startModel, bounds.start);
          if (startPos) {
            range.setStart(startPos.node, startPos.offset);
            changed = true;
          }
        }
        if (bounds.end !== endOffset) {
          var endPos = blockPositionAt(startModel, bounds.end);
          if (endPos) {
            range.setEnd(endPos.node, endPos.offset);
            changed = true;
          }
        }
      } else {
        if (startModel && startOffset >= 0) {
          var startBounds = expandWordBoundaries(startModel.joined, startOffset, startOffset);
          if (startBounds.start !== startOffset) {
            var startOnly = blockPositionAt(startModel, startBounds.start);
            if (startOnly) {
              range.setStart(startOnly.node, startOnly.offset);
              changed = true;
            }
          }
        }
        if (endModel && endOffset >= 0) {
          var endBounds = expandWordBoundaries(endModel.joined, endOffset, endOffset);
          if (endBounds.end !== endOffset) {
            var endOnly = blockPositionAt(endModel, endBounds.end);
            if (endOnly) {
              range.setEnd(endOnly.node, endOnly.offset);
              changed = true;
            }
          }
        }
      }
    } catch (e) {
      return false;
    }
    if (!changed) return false;
    try {
      return range.toString() !== before;
    } catch (e) {
      return false;
    }
  }

  function rangesEqual(a, b) {
    if (!a || !b) return false;
    try {
      return (
        a.compareBoundaryPoints(Range.START_TO_START, b) === 0 &&
        a.compareBoundaryPoints(Range.END_TO_END, b) === 0
      );
    } catch (e) {
      return false;
    }
  }

  function selectionInfo() {
    if (!learnMode) return null;
    var selection = window.getSelection();
    if (!selection || selection.isCollapsed || selection.rangeCount === 0) return null;
    var range = selection.getRangeAt(0);
    if (isUiNode(selection.anchorNode) || isUiNode(selection.focusNode)) return null;
    var anchorEl = selection.anchorNode && (selection.anchorNode.nodeType === 3
      ? selection.anchorNode.parentElement : selection.anchorNode);
    if (isEditable(anchorEl) || isPageChrome(anchorEl)) return null;

    // Partial-word drags become whole-word selections (visual selection included).
    if (snapRangeToWords(range)) {
      try {
        selection.removeAllRanges();
        selection.addRange(range);
      } catch (e) {
        // The snapped range still describes the same phrase.
      }
    }

    var rawText = '';
    try {
      rawText = range.toString();
    } catch (e) {
      rawText = '';
    }
    var text = clipQuery(rawText);
    if (!text || !LETTER.test(text)) return null;
    return { text: text, rawText: rawText, range: range };
  }

  function cancelSelectionLookup() {
    if (selectionTimer) {
      clearTimeout(selectionTimer);
      selectionTimer = 0;
    }
  }

  function clearSelectionLookupState() {
    cancelSelectionLookup();
    lastSelectionLookup = null;
  }

  function isSelectionLookupSent(info) {
    if (!lastSelectionLookup) return false;
    return lastSelectionLookup.text === info.text &&
      rangesEqual(lastSelectionLookup.range, info.range);
  }

  function sendSelectionLookup(info) {
    var cloneRange = null;
    try {
      cloneRange = info.range.cloneRange();
    } catch (e) {
      cloneRange = info.range;
    }
    var rect = rectOfRange(cloneRange);
    if (!rect) return false;
    lastSelectionLookup = { text: info.text, range: cloneRange.cloneRange() };
    paint({ range: cloneRange });
    send({ word: info.text, range: cloneRange, rect: rect });
    return true;
  }

  function scheduleSelectionLookup(delay) {
    if (!learnMode) return;
    cancelSelectionLookup();
    selectionTimer = setTimeout(function () {
      selectionTimer = 0;
      if (!learnMode) return;
      var info = selectionInfo();
      if (!info) {
        lastSelectionLookup = null;
        return;
      }
      if (isSelectionLookupSent(info)) return;
      // Single words stay tap-triggered; selecting several words opens the card.
      if (collapseSpace(info.text).split(' ').length < 2) {
        lastSelectionLookup = null;
        return;
      }
      sendSelectionLookup(info);
    }, delay == null ? SELECTION_LOOKUP_DELAY_MS : delay);
  }

  function onSelectionChange() {
    if (!learnMode) return;
    scheduleSelectionLookup();
  }

  // ---- Wiring -------------------------------------------------------------

  document.addEventListener('click', onDocumentClick, true);
  document.addEventListener('selectionchange', onSelectionChange);
  document.addEventListener('touchend', function () { scheduleSelectionLookup(120); }, { passive: true });
  document.addEventListener('mouseup', function () { scheduleSelectionLookup(); });
  window.addEventListener('scroll', function () { cancelSelectionLookup(); }, { passive: true });
  window.addEventListener('pagehide', function () { clearSelectionLookupState(); clearMarks(); });
  window.addEventListener('resize', function () { cancelSelectionLookup(); }, { passive: true });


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
      clearSelectionLookupState();
      clearMarks();
    }
  };

  window.__linguatapClearHighlight = function () {
    clearSelectionLookupState();
    clearMarks();
  };

  window.__linguatapLookupSelection = function () {
    var info = selectionInfo();
    if (!info) return false;
    cancelSelectionLookup();
    return sendSelectionLookup(info);
  };
})();
