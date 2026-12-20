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
    private var _status as String = "Buka Kamera di HP";
    private var _sendListener as ShutterSendListener? = null;
    private var _centerX as Number = 195;
    private var _centerY as Number = 193;
    private const BUTTON_RADIUS = 78;

    function initialize() {
        View.initialize();
    }

    function onShow() as Void {
        Communications.registerForPhoneAppMessages(method(:onPhoneMessage));
    }

    function onHide() as Void {
        _timer.stop();
        _pending = null;
        _sendListener = null;
        _status = "Buka Kamera di HP";
        Communications.registerForPhoneAppMessages(null);
    }

    function onUpdate(dc as Dc) as Void {
        _centerX = dc.getWidth() / 2;
        _centerY = dc.getHeight() / 2;
        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_BLACK);
        dc.clear();
        dc.drawText(_centerX, 73, Graphics.FONT_SMALL, "Take a Pict",
            Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);

        dc.setColor(0x5DE2B6, Graphics.COLOR_TRANSPARENT);
        dc.drawCircle(_centerX, _centerY, BUTTON_RADIUS);
        dc.fillCircle(_centerX, _centerY, BUTTON_RADIUS - 8);
        dc.setColor(0x092D23, Graphics.COLOR_TRANSPARENT);
        dc.drawText(_centerX, _centerY, Graphics.FONT_SMALL, "Ambil Foto",
            Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);

        dc.setColor(Graphics.COLOR_WHITE, Graphics.COLOR_TRANSPARENT);
        dc.drawText(_centerX, _centerY + 107, Graphics.FONT_TINY, _status,
            Graphics.TEXT_JUSTIFY_CENTER | Graphics.TEXT_JUSTIFY_VCENTER);
    }

    function tap(x as Number, y as Number) as Boolean {
        var dx = x - _centerX;
        var dy = y - _centerY;
        if (dx * dx + dy * dy > BUTTON_RADIUS * BUTTON_RADIUS) {
            return false;
        }
        capture();
        return true;
    }

    function capture() as Void {
        if (_pending != null) {
            return;
        }
        var id = Time.now().value().toString() + ":" + System.getTimer().toString();
        _pending = id;
        _status = "Mengirim...";
        _timer.start(method(:onTimeout), 8000, false);
        _sendListener = new ShutterSendListener(self, id);
        WatchUi.requestUpdate();
        Communications.transmit("capture:" + id, null, _sendListener as ShutterSendListener);
    }

    function onPhoneMessage(message as Communications.PhoneAppMessage) as Void {
        var data = message.data;
        var id = _pending;
        if (id == null || !(data instanceof Lang.String)) {
            return;
        }
        var prefix = "result:" + id + ":";
        var response = data as String;
        if (response.find(prefix) != 0) {
            return;
        }
        var code = response.substring(prefix.length(), response.length()) as String;
        if (code.equals("pressed")) {
            finish("Shutter ditekan");
        } else if (code.equals("open_camera")) {
            finish("Buka Kamera di HP");
        } else if (code.equals("calibrate")) {
            finish("Kalibrasi di HP");
        } else if (code.equals("inactive")) {
            finish("Mulai sesi di HP");
        } else {
            finish("Shutter gagal");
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

    private function finish(status as String) as Void {
        _timer.stop();
        _pending = null;
        _sendListener = null;
        _status = status;
        WatchUi.requestUpdate();
    }
}

class ShutterInput extends WatchUi.BehaviorDelegate {
    private var _view as ShutterView;

    function initialize(view as ShutterView) {
        BehaviorDelegate.initialize();
        _view = view;
    }

    function onTap(event as ClickEvent) as Boolean {
        var coordinates = event.getCoordinates();
        return _view.tap(coordinates[0], coordinates[1]);
    }

    function onSelect() as Boolean {
        _view.capture();
        return true;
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
