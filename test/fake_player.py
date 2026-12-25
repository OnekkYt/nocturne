"""A pretend Spotify for the in-game test. Run it on a private bus:
dbus-run-session -- sh -c 'python3 test/fake_player.py & NOCTURNE_FAKE_PLAYER=1 ./gradlew runClientGameTest'
"""
import os
import time

import dbus
import dbus.mainloop.glib
import dbus.service
from gi.repository import GLib

PLAYER = "org.mpris.MediaPlayer2.Player"
SONGS = [("The One That Got Away", "Katy Perry", "Teenage Dream", 227), ("Second song", "Nobody Real", "Nothing", 100)]


class Player(dbus.service.Object):
    def __init__(self, bus):
        super().__init__(bus, "/org/mpris/MediaPlayer2")
        self.song, self.playing, self.start = 0, True, time.time() - 30

    def props(self):
        title, artist, album, length = SONGS[self.song]
        return {
            "PlaybackStatus": "Playing" if self.playing else "Paused",
            "Position": dbus.Int64((time.time() - self.start) * 1e6),
            "CanPlay": True, "CanPause": True, "CanGoNext": True, "CanGoPrevious": True, "CanControl": True,
            "Metadata": dbus.Dictionary({
                "mpris:trackid": dbus.ObjectPath(f"/song/{self.song}"), "mpris:length": dbus.Int64(length * 1000000),
                "xesam:title": title, "xesam:artist": dbus.Array([artist], "s"), "xesam:album": album,
                **({"mpris:artUrl": "file://" + os.environ["FAKE_ART"]} if self.song and "FAKE_ART" in os.environ else {}),
            }, "sv"),
        }

    def changed(self):
        self.PropertiesChanged(PLAYER, {k: v for k, v in self.props().items() if k != "Position"}, [])

    @dbus.service.signal(dbus.PROPERTIES_IFACE, "sa{sv}as")
    def PropertiesChanged(self, iface, changed, gone):
        pass

    @dbus.service.method(dbus.PROPERTIES_IFACE, "ss", "v")
    def Get(self, iface, name):
        return self.props()[name]

    @dbus.service.method(dbus.PROPERTIES_IFACE, "s", "a{sv}")
    def GetAll(self, iface):
        return self.props() if iface == PLAYER else {"Identity": "Spotify"}

    @dbus.service.method(PLAYER)
    def PlayPause(self):
        self.playing = not self.playing
        self.changed()

    @dbus.service.method(PLAYER)
    def Next(self):
        self.song, self.start = 1, time.time()
        self.changed()


dbus.mainloop.glib.DBusGMainLoop(set_as_default=True)
session = dbus.SessionBus()
name = dbus.service.BusName("org.mpris.MediaPlayer2.spotify", session)
player = Player(session)
GLib.MainLoop().run()
