package io.github.omegadestroyer.pairfree.brands

import io.github.omegadestroyer.pairfree.bluetooth.Brand
import io.github.omegadestroyer.pairfree.bluetooth.ControlLink
import io.github.omegadestroyer.pairfree.bluetooth.GattSpec
import io.github.omegadestroyer.pairfree.bluetooth.GattUuids
import io.github.omegadestroyer.pairfree.bluetooth.LeTarget
import io.github.omegadestroyer.pairfree.bluetooth.Paired
import io.github.omegadestroyer.pairfree.eq.BandEqTarget
import io.github.omegadestroyer.pairfree.eq.EqSource
import io.github.omegadestroyer.pairfree.eq.EqTarget
import io.github.omegadestroyer.pairfree.eq.TozoBandEq
import io.github.omegadestroyer.pairfree.protocol.EarbudState
import io.github.omegadestroyer.pairfree.protocol.EqLayout
import io.github.omegadestroyer.pairfree.protocol.Model
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoModel
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoModels
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoSession
import io.github.omegadestroyer.pairfree.protocol.tozo.TozoWire
import java.io.IOException

/**
 * TOZO (`tozo-ble-v1`, docs/tozo/). Recognised by the model names of `TOZO.apk` (5.5.1) and,
 * as a fallback, by the brand word "TOZO". Not tried on any device in PairFree yet.
 */
object TozoSpec : BrandSpec(Brand.TOZO) {
    override val officialApp = "TOZO"

    /** The words and confirmations of the brand's rows: data/tozo/rows.json (tools/gen_brand_rows.py). */
    override val rows get() = io.github.omegadestroyer.pairfree.rows.TozoRows.data

    override val offersRecording: Boolean get() = false

    private fun product(device: Paired): TozoModel? =
        TozoModels.ALL.firstOrNull { it.name == device.model } ?: TozoModels.fromName(device.name)

    override fun paired(address: String, name: String, uuids: List<String>): Paired? {
        val known = TozoModels.fromName(name)
        if (known == null && !name.contains("TOZO", ignoreCase = true)) return null
        return Paired(address, name, brand, TozoWire.CONTROL_SERVICE, known?.name)
    }

    override fun model(device: Paired, state: EarbudState): Model? {
        val p = product(device) ?: return Model(code = device.name, names = listOf(device.name), family = "tozo-ble-v1")
        return Model(code = p.name, names = p.names, family = "tozo-ble-v1")
    }

    override fun driver(device: Paired, host: DriverHost): BrandDriver = TozoDriver(host, product(device))

    override fun eqOffline(device: Paired): Pair<EqLayout, EqTarget>? {
        val target = BandEqTarget(TozoBandEq())
        return target.layout to target
    }

    override suspend fun open(env: OpenEnv, device: Paired, driver: BrandDriver): ControlLink {
        val transport = env.transport
        val spec = GattSpec(GattUuids(TozoWire.CONTROL_SERVICE, TozoWire.NOTIFY_UUID, TozoWire.WRITE_UUID, 512))
        suspend fun connectTo(target: LeTarget): ControlLink? = try {
            env.note("TOZO GATT service ${TozoWire.CONTROL_SERVICE}")
            env.hold(transport.gatt(target, spec, env.linkLog)).apply { connect() }
        } catch (e: IOException) {
            env.note("TOZO GATT unavailable: ${e.message}")
            null
        }
        connectTo(transport.at(device.address))?.let { return it }
        if (transport.mayScan) {
            val names = product(device)?.names ?: listOf(device.name)
            val found = transport.findNamedLe(names, device.address, env.linkLog)
            if (found != null) connectTo(found)?.let { return it }
        }
        throw IOException("No TOZO GATT control service was found for ${device.name}")
    }
}

private class TozoDriver(host: DriverHost, private val product: TozoModel?) : TalkDriver<ByteArray, TozoSession>(host) {
    override fun talk(opened: ControlLink): TozoSession = TozoSession(product)

    override fun sendEq(frames: List<ByteArray>) {
        val t = talk ?: return
        if (!host.connected) return
        send(t, frames)
    }

    override fun eqSource(device: Paired, model: Model?): EqSource? {
        val t = talk ?: return null
        val target = BandEqTarget(TozoBandEq(t))
        return EqSource(t, target.layout, target)
    }
}
