package com.djfusionpro

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiOutputPort
import android.media.midi.MidiManager
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper
import java.io.Closeable

/**
 * Android MIDI host. Controllers transmit through their output port; the app
 * opens that port as an input and receives raw MIDI messages.
 */
class ControllerMidi(context: Context, private val listener: Listener) : Closeable {
    interface Listener {
        fun onDevicesChanged(names: List<String>)
        fun onMidiMessage(deviceName: String, status: Int, data1: Int, data2: Int)
    }

    private val manager = context.getSystemService(Context.MIDI_SERVICE) as? MidiManager
    private val handler = Handler(Looper.getMainLooper())
    private val opened = LinkedHashMap<Int, Pair<MidiDevice, MutableList<MidiOutputPort>>>()
    private val names = LinkedHashMap<Int, String>()

    private val deviceCallback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(info: MidiDeviceInfo) {
            attach(info)
            publish()
        }
        override fun onDeviceRemoved(info: MidiDeviceInfo) {
            detach(info.id)
            publish()
        }
    }

    init {
        manager?.registerDeviceCallback(deviceCallback, handler)
        manager?.devices?.forEach { attach(it) }
        publish()
    }

    private fun attach(info: MidiDeviceInfo) {
        val outputPorts = info.ports.filter { it.type == MidiDeviceInfo.PortInfo.TYPE_OUTPUT }
        if (outputPorts.isEmpty() || opened.containsKey(info.id)) return
        val props = info.properties
        val product = props.getString(MidiDeviceInfo.PROPERTY_PRODUCT)
        val manufacturer = props.getString(MidiDeviceInfo.PROPERTY_MANUFACTURER)
        val rawName = props.getString(MidiDeviceInfo.PROPERTY_NAME) ?: product ?: "MIDI controller"
        val name = listOfNotNull(manufacturer, product ?: rawName)
            .distinct().joinToString(" ").ifBlank { rawName }
        names[info.id] = name
        manager?.openDevice(info, { device ->
            if (device == null) return@openDevice
            if (opened.containsKey(info.id)) { device.close(); return@openDevice }
            val ports = mutableListOf<MidiOutputPort>()
            outputPorts.forEach { portInfo ->
                val port = device.openOutputPort(portInfo.portNumber) ?: return@forEach
                ports.add(port)
                port.connect(object : MidiReceiver() {
                    override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
                        var i = offset
                        val end = (offset + count).coerceAtMost(msg.size)
                        while (i < end) {
                            val status = msg[i].toInt() and 0xFF
                            if (status == 0xF0) {
                                i++
                                while (i < end && (msg[i].toInt() and 0xFF) != 0xF7) i++
                                i++
                                continue
                            }
                            val command = status and 0xF0
                            val size = if (command == 0xC0 || command == 0xD0 || status >= 0xF0) 1 else 2
                            if (status < 0xF0 && i + size < end) {
                                val a = msg[i + 1].toInt() and 0x7F
                                val b = if (size == 2) msg[i + 2].toInt() and 0x7F else 0
                                handler.post { listener.onMidiMessage(name, status, a, b) }
                                i += size + 1
                            } else i++
                        }
                    }
                })
            }
            opened[info.id] = device to ports
            publish()
        }, handler)
    }

    private fun detach(id: Int) {
        opened.remove(id)?.let { (device, ports) ->
            ports.forEach { try { it.close() } catch (_: Exception) {} }
            try { device.close() } catch (_: Exception) {}
        }
        names.remove(id)
    }

    private fun publish() {
        listener.onDevicesChanged(names.values.toList())
    }

    override fun close() {
        manager?.unregisterDeviceCallback(deviceCallback)
        opened.keys.toList().forEach { detach(it) }
    }
}
