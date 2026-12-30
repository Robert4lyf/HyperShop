using Toybox.Graphics;
using Toybox.Lang;
using Toybox.WatchUi;

//
// An aisle's rows, drawn rather than left to CheckboxMenu: on the Forerunner
// 245 the system menu draws the box only on the focused row, so a ticked item
// one row away looked exactly like one still to get. Here every row shows its
// state: an empty ring to get, a green tick with the name greyed and struck
// through once ticked.
//
class ItemRow extends WatchUi.CustomMenuItem {

    private const GREEN = 0x3DBE5C;
    private const DIM = 0x8A8A8A;

    private var _label as Lang.String;
    private var _sub as Lang.String or Null;
    private var _done as Lang.Boolean;

    function initialize(id as Lang.Number, label as Lang.String, sub as Lang.String or Null, done as Lang.Boolean) {
        CustomMenuItem.initialize(id, {});
        _label = label;
        _sub = sub;
        _done = done;
    }

    function isDone() as Lang.Boolean {
        return _done;
    }

    //! The name too: the phone can change an item's amount or swap it while its row is on screen.
    function setState(label as Lang.String, done as Lang.Boolean, sub as Lang.String or Null) as Void {
        _label = label;
        _done = done;
        _sub = sub;
    }

    function draw(dc as Graphics.Dc) as Void {
        var w = dc.getWidth();
        var h = dc.getHeight();
        var focused = isFocused();
        var cy = h / 2;
        var r = focused ? 12 : 9;
        var cx = 38;
        if (_done) {
            dc.setColor(GREEN, GREEN);
            dc.fillCircle(cx, cy, r);
            dc.setColor(Graphics.COLOR_BLACK, Graphics.COLOR_TRANSPARENT);
            dc.setPenWidth(3);
            dc.drawLine(cx - r / 2, cy, cx - r / 6, cy + r / 2);
            dc.drawLine(cx - r / 6, cy + r / 2, cx + r / 2, cy - r / 3);
        } else {
            dc.setColor(focused ? Graphics.COLOR_WHITE : DIM, Graphics.COLOR_TRANSPARENT);
            dc.setPenWidth(2);
            dc.drawCircle(cx, cy, r);
        }
        dc.setPenWidth(1);

        var x = cx + r + 10;
        var room = w - x - 24;
        var sub = focused ? _sub : null;
        var subH = sub != null ? dc.getFontHeight(Graphics.FONT_XTINY) : 0;
        var font = Graphics.FONT_SMALL;
        var text = fit(dc, _label, font, room);
        if (focused) {
            // The whole name on the row you are about to tick: one line in the
            // large font, else the small one, else wrapped onto two lines.
            var lines = wrapped(dc, room, h - subH - 4);
            font = lines[0] as Graphics.FontType;
            text = lines[1] as Lang.String;
        }
        var textH = dc.getTextDimensions(text, font)[1];
        var lineH = dc.getFontHeight(font);
        var top = cy - (textH + subH) / 2;
        dc.setColor(_done ? DIM : Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
        dc.drawText(x, top, font, text, Graphics.TEXT_JUSTIFY_LEFT);
        if (_done) {
            // A strike through each line of the name.
            dc.setPenWidth(2);
            var parts = split(text);
            for (var i = 0; i < parts.size(); i++) {
                var y = top + i * lineH + lineH / 2;
                dc.drawLine(x, y, x + dc.getTextWidthInPixels(parts[i], font), y);
            }
            dc.setPenWidth(1);
        }
        if (sub != null) {
            dc.setColor(DIM, Graphics.COLOR_TRANSPARENT);
            dc.drawText(x, top + textH, Graphics.FONT_XTINY, fit(dc, sub as Lang.String, Graphics.FONT_XTINY, room), Graphics.TEXT_JUSTIFY_LEFT);
        }
    }

    //! [font, text] for the focused row: the largest that shows all of the
    //! name in [room] × [height], wrapping to two lines before it cuts.
    private function wrapped(dc as Graphics.Dc, room as Lang.Number, height as Lang.Number) as Lang.Array {
        if (dc.getTextWidthInPixels(_label, Graphics.FONT_MEDIUM) <= room) {
            return [Graphics.FONT_MEDIUM, _label];
        }
        if (dc.getTextWidthInPixels(_label, Graphics.FONT_SMALL) <= room) {
            return [Graphics.FONT_SMALL, _label];
        }
        var fonts = [Graphics.FONT_SMALL, Graphics.FONT_TINY] as Lang.Array<Graphics.FontType>;
        for (var i = 0; i < fonts.size(); i++) {
            var lines = Graphics.fitTextToArea(_label, fonts[i], room, height, false);
            if (lines != null) {
                return [fonts[i], lines];
            }
        }
        var cut = Graphics.fitTextToArea(_label, Graphics.FONT_TINY, room, height, true);
        return [Graphics.FONT_TINY, cut != null ? cut : fit(dc, _label, Graphics.FONT_TINY, room)];
    }

    //! The lines of a wrapped name.
    private function split(text as Lang.String) as Lang.Array<Lang.String> {
        var parts = [] as Lang.Array<Lang.String>;
        var rest = text;
        var at = rest.find("\n");
        while (at != null) {
            parts.add(rest.substring(0, at as Lang.Number) as Lang.String);
            rest = rest.substring((at as Lang.Number) + 1, rest.length()) as Lang.String;
            at = rest.find("\n");
        }
        parts.add(rest);
        return parts;
    }
}

//! [s] cut to [room] pixels, with ".." when it had to be.
function fit(dc as Graphics.Dc, s as Lang.String, font as Graphics.FontType, room as Lang.Number) as Lang.String {
    if (dc.getTextWidthInPixels(s, font) <= room) {
        return s;
    }
    var n = s.length();
    while (n > 1 && dc.getTextWidthInPixels(s.substring(0, n) + "..", font) > room) {
        n -= 1;
    }
    return s.substring(0, n) + "..";
}

//! The aisle's name above its rows.
class AisleTitle extends WatchUi.Drawable {

    private var _name as Lang.String;

    function initialize(name as Lang.String) {
        Drawable.initialize({});
        _name = name;
    }

    function draw(dc as Graphics.Dc) as Void {
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_BLACK);
        dc.clear();
        dc.drawText(
            dc.getWidth() / 2,
            dc.getHeight() / 2,
            Graphics.FONT_SMALL,
            _name,
            Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER
        );
    }
}

//! An aisle's name across the list, with how many are left in it. Selecting
//! it does nothing; a tick moves past it to the next item to get.
class HeaderRow extends WatchUi.CustomMenuItem {

    private const ACCENT = 0x3DBE5C;
    private const DIM = 0x8A8A8A;

    private var _name as Lang.String;
    private var _count as Lang.String or Null;

    function initialize(id as Lang.Object, name as Lang.String, count as Lang.String or Null) {
        CustomMenuItem.initialize(id, {});
        _name = name;
        _count = count;
    }

    function setCount(count as Lang.String or Null) as Void {
        _count = count;
    }

    function draw(dc as Graphics.Dc) as Void {
        var w = dc.getWidth();
        var cy = dc.getHeight() / 2;
        dc.setColor(ACCENT, Graphics.COLOR_TRANSPARENT);
        dc.drawText(28, cy, Graphics.FONT_XTINY, _name.toUpper(), Graphics.TEXT_JUSTIFY_LEFT | Graphics.TEXT_JUSTIFY_VCENTER);
        if (_count != null) {
            dc.setColor(DIM, Graphics.COLOR_TRANSPARENT);
            dc.drawText(w - 28, cy, Graphics.FONT_XTINY, _count as Lang.String, Graphics.TEXT_JUSTIFY_RIGHT | Graphics.TEXT_JUSTIFY_VCENTER);
        }
        dc.setColor(0x333333, Graphics.COLOR_TRANSPARENT);
        dc.drawLine(28, dc.getHeight() - 2, w - 28, dc.getHeight() - 2);
    }
}

//! A plain row: the status line, Undo, Settings.
class TextRow extends WatchUi.CustomMenuItem {

    private const DIM = 0x8A8A8A;
    private const MARGIN = 12;

    private var _label as Lang.String;
    private var _sub as Lang.String or Null;

    function initialize(id as Lang.Object, label as Lang.String, sub as Lang.String or Null) {
        CustomMenuItem.initialize(id, {});
        _label = label;
        _sub = sub;
    }

    function setText(label as Lang.String, sub as Lang.String or Null) as Void {
        _label = label;
        _sub = sub;
    }

    function draw(dc as Graphics.Dc) as Void {
        var w = dc.getWidth();
        var h = dc.getHeight();
        var font = isFocused() ? Graphics.FONT_SMALL : Graphics.FONT_TINY;
        var textH = dc.getFontHeight(font);
        var subH = _sub != null ? dc.getFontHeight(Graphics.FONT_XTINY) : 0;
        var top = (h - textH - subH) / 2;
        // Centred, so one too long would lose both its ends: "Undo" itself, before a long name.
        var room = w - 2 * MARGIN;
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
        dc.drawText(w / 2, top, font, fit(dc, _label, font, room), Graphics.TEXT_JUSTIFY_CENTER);
        if (_sub != null) {
            dc.setColor(DIM, Graphics.COLOR_TRANSPARENT);
            dc.drawText(w / 2, top + textH, Graphics.FONT_XTINY, fit(dc, _sub as Lang.String, Graphics.FONT_XTINY, room), Graphics.TEXT_JUSTIFY_CENTER);
        }
    }
}
