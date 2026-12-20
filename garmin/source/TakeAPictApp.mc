import Toybox.Application;
import Toybox.Communications;
import Toybox.Graphics;
import Toybox.Lang;
import Toybox.System;
import Toybox.Time;
import Toybox.Timer;
import Toybox.WatchUi;

class TakeAPictApp extends Application.AppBase {
    private var _view as ShutterView;

    function initialize() {
        AppBase.initialize();
        _view = new ShutterView();
    }

    function getInitialView() as [Views] or [Views, InputDelegates] {
        return [_view, new ShutterInput(_view)];
    }
}

class ShutterView extends WatchUi.View {
    private var _pending as String? = null;
    private var _timer as Timer.Timer = new Timer.Timer();
    private var _mode as String? = null;
    private var _feedback as String = "";
    private var _sendListener as ShutterSendListener? = null;
    private var _centerX as Number = 195;
    private var _shutterY as Number = 146;
    private var _radius as Number = 67;
    private var _controlsY as Number = 252;
    private var _controlOffset as Number = 61;
    private var _controlWidth as Number = 104;
    private var _controlHeight as Number = 52;

    function initialize() {
        View.initialize();
    }

    function onShow() as Void {
        Communications.registerForPhoneAppMessages(method(:onPhoneMessage));
        send("state");
    }

    function onHide() as Void {
        _timer.stop();
        _pending = null;
        _sendListener = null;
        _feedback = "";
        _mode = null;
        Communications.registerForPhoneAppMessages(null);
    }

    function onUpdate(dc as Dc) as Void {
        var width = dc.getWidth();
        var height = dc.getHeight();
        _centerX = width / 2;
        _shutterY = height * 37 / 100;
        _radius = width * 17 / 100;
        _controlsY = height * 64 / 100;
        _controlOffset = width * 16 / 100;
        _controlWidth = width * 28 / 100;
        _controlHeight = height * 13 / 100;
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_BLACK);
        dc.clear();

        dc.drawCircle(_centerX, _shutterY, _radius);
        dc.fillCircle(_centerX, _shutterY, _radius - 8);

        drawControl(dc, _centerX - _controlOffset, "Mode");
        drawControl(dc, _centerX + _controlOffset, "Flip");

        var modeLabel = "--";
        var mode = _mode;
        if (mode != null && mode.equals("photo")) {
            modeLabel = "Photo";
        } else if (mode != null && mode.equals("video")) {
            modeLabel = "Video";
        }
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
        dc.drawText(_centerX, height * 79 / 100, Graphics.FONT_TINY, "Camera mode: " + modeLabel,
            Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);

        dc.setColor(0xE0AD84, Graphics.COLOR_TRANSPARENT);
        dc.drawText(_centerX, height * 87 / 100, Graphics.FONT_XTINY, _feedback,
            Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);
    }

    private function drawControl(dc as Dc, x as Number, label as String) as Void {
        dc.setColor(0x292929, Graphics.COLOR_TRANSPARENT);
        dc.fillRoundedRectangle(x - _controlWidth / 2, _controlsY - _controlHeight / 2,
            _controlWidth, _controlHeight, 17);
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
        dc.drawText(x, _controlsY, Graphics.FONT_TINY, label,
            Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);
    }

    function tap(x as Number, y as Number) as Boolean {
        var dx = x - _centerX;
        var dy = y - _shutterY;
        if (dx * dx + dy * dy <= _radius * _radius) {
            capture();
            return true;
        }
        if (y < _controlsY - _controlHeight / 2 || y > _controlsY + _controlHeight / 2) {
            return false;
        }
        if (x >= _centerX - _controlOffset - _controlWidth / 2 &&
            x <= _centerX - _controlOffset + _controlWidth / 2) {
            switchMode();
            return true;
        }
        if (x >= _centerX + _controlOffset - _controlWidth / 2 &&
            x <= _centerX + _controlOffset + _controlWidth / 2) {
            flipCamera();
            return true;
        }
        return false;
    }

    function capture() as Void {
        send("shutter");
    }

    function switchMode() as Void {
        var mode = _mode;
        send(mode != null && mode.equals("video") ? "mode_photo" : "mode_video");
    }

    function flipCamera() as Void {
        send("flip");
    }

    private function send(command as String) as Void {
        if (_pending != null) {
            return;
        }
        var id = Time.now().value().toString() + ":" + System.getTimer().toString();
        _pending = id;
        _feedback = "";
        _timer.start(method(:onTimeout), 8000, false);
        _sendListener = new ShutterSendListener(self, id);
        WatchUi.requestUpdate();
        Communications.transmit(command + ":" + id, null, _sendListener as ShutterSendListener);
    }

    function onPhoneMessage(message as Communications.PhoneAppMessage) as Void {
        var data = message.data;
        if (!(data instanceof Lang.String)) {
            return;
        }
        var response = data as String;
        if (response.find("mode:") == 0) {
            setMode(response.substring(5, response.length()) as String);
            WatchUi.requestUpdate();
            return;
        }
        var id = _pending;
        if (id == null) {
            return;
        }
        var prefix = "result:" + id + ":";
        if (response.find(prefix) != 0) {
            return;
        }
        var code = response.substring(prefix.length(), response.length()) as String;
        var separator = code.find(":");
        if (separator != null) {
            setMode(code.substring(separator + 1, code.length()) as String);
            code = code.substring(0, separator) as String;
        }
        if (code.equals("pressed") || code.equals("ok")) {
            finish("");
        } else if (code.equals("open_camera")) {
            _mode = null;
            finish("Buka Kamera di HP");
        } else if (code.equals("calibrate")) {
            finish("Kalibrasi di HP");
        } else if (code.equals("inactive")) {
            _mode = null;
            finish("Mulai sesi di HP");
        } else if (code.equals("recording")) {
            finish("Hentikan rekaman dulu");
        } else if (code.equals("busy")) {
            finish("Coba lagi");
        } else {
            finish("Kontrol gagal");
        }
    }

    private function setMode(mode as String) as Void {
        if (mode.equals("photo") || mode.equals("video")) {
            _mode = mode;
        }
    }

    function onSendError(id as String) as Void {
        var pending = _pending;
        if (pending != null && pending.equals(id)) {
            finish("Cek Bluetooth");
        }
    }

    function onTimeout() as Void {
        finish("Cek sesi di HP");
    }

    private function finish(feedback as String) as Void {
        _timer.stop();
        _pending = null;
        _sendListener = null;
        _feedback = feedback;
        WatchUi.requestUpdate();
    }
}

class ShutterInput extends WatchUi.InputDelegate {
    private var _view as ShutterView;

    function initialize(view as ShutterView) {
        InputDelegate.initialize();
        _view = view;
    }

    function onTap(event as ClickEvent) as Boolean {
        var coordinates = event.getCoordinates();
        return _view.tap(coordinates[0], coordinates[1]);
    }

    function onKey(event as KeyEvent) as Boolean {
        var key = event.getKey();
        if (key == WatchUi.KEY_ENTER || key == WatchUi.KEY_START) {
            _view.capture();
            return true;
        }
        if (key == WatchUi.KEY_UP) {
            _view.switchMode();
            return true;
        }
        if (key == WatchUi.KEY_DOWN) {
            _view.flipCamera();
            return true;
        }
        return false;
    }
}

class ShutterSendListener extends Communications.ConnectionListener {
    private var _view as ShutterView;
    private var _id as String;

    function initialize(view as ShutterView, id as String) {
        ConnectionListener.initialize();
        _view = view;
        _id = id;
    }

    function onComplete() as Void {}

    function onError() as Void {
        _view.onSendError(_id);
    }
}
