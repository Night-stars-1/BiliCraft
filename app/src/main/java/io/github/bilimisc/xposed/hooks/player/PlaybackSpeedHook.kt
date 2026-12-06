package io.github.bilimisc.xposed.hooks.player

import android.view.MotionEvent
import io.github.bilimisc.xposed.dex.DexFinder
import io.github.bilimisc.xposed.util.HookEnv
import io.github.bilimisc.xposed.util.callMethodOrNull
import io.github.bilimisc.xposed.util.findClassOrNull
import io.github.bilimisc.xposed.util.findMethodOrNull
import io.github.bilimisc.xposed.util.getFieldOrNull
import io.github.bilimisc.xposed.util.setFieldOrNull
import java.lang.reflect.Modifier

/**
 * Handles:
 * - forbid_player_long_click_accelerate (禁用播放器长按加速)
 * - default_speed (视频默认播放速度)
 * - long_press_speed (长按播放速度设置)
 */
object PlaybackSpeedHook {

    fun install() {
        installDisableLongPress()
        installDefaultSpeed()
        installLongPressSpeed()
    }

    private fun installDisableLongPress() {
        // 1. DexKit-resolved SimpleOnGestureListener#onLongPress in Bilibili player packages
        DexFinder.symbols.playerGestureOnLongPressMethods.forEachIndexed { idx, desc ->
            DexFinder.loadMethod(desc)?.let { method ->
                HookEnv.hook(method, id = "player_disable_long_press_dk_$idx") { chain ->
                    if (HookEnv.config.forbidPlayerLongClickAccelerate) {
                        return@hook null
                    }
                    chain.proceed()
                }
            }
        }

        // 2. Known GestureService long press listener classes (7.32+ / 8.x)
        val knownClasses = arrayOf(
            "com.bilibili.playerbizcommon.gesture.GestureService\$initInnerLongPressListener\$1\$onLongPress\$1",
            "com.bilibili.playerbizcommon.gesture.GestureService\$initInnerLongPressListener\$1\$onLongPressEnd\$1",
            "tv.danmaku.biliplayerimpl.gesture.GestureService\$initInnerLongPressListener\$1\$onLongPress\$1",
            "tv.danmaku.biliplayerimpl.gesture.GestureService\$initInnerLongPressListener\$1\$onLongPressEnd\$1",
        )
        knownClasses.forEachIndexed { idx, clsName ->
            clsName.findClassOrNull()?.findMethodOrNull("invoke", Any::class.java)?.let { method ->
                HookEnv.hook(method, id = "player_disable_long_press_known_$idx") { chain ->
                    if (HookEnv.config.forbidPlayerLongClickAccelerate) {
                        return@hook true
                    }
                    chain.proceed()
                }
            }
        }
        "tv.danmaku.biliplayerimpl.gesture.GestureService\$mTouchListener\$1"
            .findClassOrNull()
            ?.findMethodOrNull("onLongPress", MotionEvent::class.java)
            ?.let { method ->
                HookEnv.hook(method, id = "player_disable_long_press_legacy") { chain ->
                    if (HookEnv.config.forbidPlayerLongClickAccelerate) {
                        return@hook null
                    }
                    chain.proceed()
                }
            }
        // 3. Theseus TripleSpeedService long-press listener (8.x & 9.x)
        "com.bilibili.ship.theseus.united.player.TripleSpeedService\$runOldTripleSpeed\$1\$listener\$1"
            .findClassOrNull()
            ?.findMethodOrNull("onLongPress", MotionEvent::class.java)
            ?.let { method ->
                HookEnv.hook(method, id = "player_disable_long_press_theseus") { chain ->
                    if (HookEnv.config.forbidPlayerLongClickAccelerate) {
                        return@hook false
                    }
                    chain.proceed()
                }
                HookEnv.logI("PlaybackSpeedHook: hooked theseus TripleSpeedService#onLongPress")
            }
    }

    private fun installDefaultSpeed() {
        val sym = DexFinder.symbols

        // 1a. PlaySpeedManagerImpl constructor (Bilibili 8.x/9.x tangram player speed state)
        DexFinder.loadConstructor(sym.playSpeedManagerImplCtor)?.let { ctor ->
            HookEnv.hook(ctor, id = "default_speed_manager_ctor") { chain ->
                val result = chain.proceed()
                val targetSpeed = HookEnv.config.defaultSpeed
                if (targetSpeed != 1.0f) {
                    val self = chain.thisObject
                    if (self != null) {
                        for (field in self.javaClass.declaredFields) {
                            runCatching {
                                field.isAccessible = true
                                val holder = field.get(self) ?: return@runCatching
                                val cur = holder.callMethodOrNull("getValue") as? Float
                                if (cur == 1.0f) {
                                    holder.callMethodOrNull("setValue", targetSpeed)
                                    HookEnv.logD("Default speed applied via PlaySpeedManagerImpl: ${targetSpeed}x")
                                    return@hook result
                                }
                            }
                        }
                    }
                }
                result
            }
            HookEnv.logI("PlaybackSpeedHook: hooked ${ctor.declaringClass.name}")
        }

        // 1b. PlaySpeedControllerImpl constructor (Bilibili 9.x theseus2 kntr/Compose player)
        "kntr.common.dionysus.basic.provider.PlaySpeedControllerImpl"
            .findClassOrNull()
            ?.declaredConstructors
            ?.firstOrNull { it.parameterCount == 0 }
            ?.let { ctor ->
                HookEnv.hook(ctor, id = "default_speed_controller_kntr_ctor") { chain ->
                    val result = chain.proceed()
                    val targetSpeed = HookEnv.config.defaultSpeed
                    if (targetSpeed != 1.0f) {
                        val self = chain.thisObject
                        if (self != null) {
                            runCatching {
                                self.callMethodOrNull("i", targetSpeed)
                                    ?: self.javaClass.declaredFields.forEach { f ->
                                        f.isAccessible = true
                                        val v = f.get(self) ?: return@forEach
                                        val cur = v.callMethodOrNull("getFloatValue") as? Float
                                        if (cur == 1.0f) {
                                            v.callMethodOrNull("setFloatValue", targetSpeed)
                                        }
                                    }
                                HookEnv.logD("Default speed applied via PlaySpeedControllerImpl: ${targetSpeed}x")
                            }
                        }
                    }
                    result
                }
                HookEnv.logI("PlaybackSpeedHook: hooked kntr PlaySpeedControllerImpl")
            }

        // 2. PlayerCoreServiceV2#onPrepared fallback (applies speed to IMediaPlayer on prepare)
        DexFinder.loadMethod(sym.playerOnPreparedMethod)?.let { method ->
            val setSpeedMethod = method.declaringClass.declaredMethods.firstOrNull { m ->
                !Modifier.isStatic(m.modifiers) &&
                    m.returnType == Void.TYPE &&
                    m.parameterCount == 1 &&
                    m.parameterTypes[0] == Float::class.javaPrimitiveType
            }
            HookEnv.hook(method, id = "default_speed_on_prepared") { chain ->
                val result = chain.proceed()
                val targetSpeed = HookEnv.config.defaultSpeed
                if (targetSpeed != 1.0f && setSpeedMethod != null && chain.thisObject != null) {
                    runCatching {
                        setSpeedMethod.isAccessible = true
                        setSpeedMethod.invoke(chain.thisObject, targetSpeed)
                        HookEnv.logD("Default speed applied onPrepared: ${targetSpeed}x")
                    }
                }
                result
            }
        }
    }

    private fun installLongPressSpeed() {
        val sym = DexFinder.symbols

        // 1. Unite player TripleSpeedService 4-arg constructor (args[1] is Float speed)
        DexFinder.loadConstructor(sym.tripleSpeedUniteCtor)?.let { ctor ->
            HookEnv.hook(ctor, id = "long_press_speed_unite_ctor") { chain ->
                val cfg = HookEnv.config
                if (!cfg.forbidPlayerLongClickAccelerate && cfg.longPressSpeedPercent != 300) {
                    val args = chain.args.toTypedArray()
                    if (args.size >= 2 && args[1] is Float) {
                        args[1] = cfg.longPressSpeed
                        return@hook chain.proceed(args)
                    }
                }
                chain.proceed()
            }
            HookEnv.logI("PlaybackSpeedHook: hooked TripleSpeedServiceUnite ctor")
        }

        // 2. Legacy / alternate TripleSpeedService (F)V methods
        sym.tripleSpeedMethods.forEachIndexed { idx, desc ->
            DexFinder.loadMethod(desc)?.let { method ->
                HookEnv.hook(method, id = "long_press_speed_method_$idx") { chain ->
                    val cfg = HookEnv.config
                    if (!cfg.forbidPlayerLongClickAccelerate && cfg.longPressSpeedPercent != 300) {
                        val args = chain.args.toTypedArray()
                        if (args.isNotEmpty() && args[0] is Float) {
                            args[0] = cfg.longPressSpeed
                            return@hook chain.proceed(args)
                        }
                    }
                    chain.proceed()
                }
            }
        }

        // 3. Known TripleSpeedService lambda class with $speed field (8.x)
        "com.bilibili.ship.theseus.united.player.TripleSpeedService\$runOldTripleSpeed\$1\$listener\$1\$onLongPress\$1"
            .findClassOrNull()
            ?.declaredConstructors
            ?.forEachIndexed { idx, ctor ->
                HookEnv.hook(ctor, id = "long_press_speed_old_lambda_$idx") { chain ->
                    val res = chain.proceed()
                    val cfg = HookEnv.config
                    if (!cfg.forbidPlayerLongClickAccelerate && cfg.longPressSpeedPercent != 300) {
                        chain.thisObject?.setFieldOrNull("\$speed", cfg.longPressSpeed)
                    }
                    res
                }
            }
        // 4. Bilibili 9.x theseus2 TripleSpeedService (supports both custom speed and disable long-press)
        listOf(
            "com.bilibili.ship.theseus2.united.player.TripleSpeedService\$beginTemporarySpeed\$1",
            "com.bilibili.ship.theseus2.united.player.TripleSpeedService\$beginTemporarySpeed\$1\$1",
        ).forEachIndexed { clsIdx, clsName ->
            clsName.findClassOrNull()?.let { cls ->
                cls.declaredConstructors.forEachIndexed { cIdx, ctor ->
                    if (ctor.parameterTypes.getOrNull(1) == Float::class.javaPrimitiveType) {
                        HookEnv.hook(ctor, id = "long_press_speed_theseus2_${clsIdx}_$cIdx") { chain ->
                            val cfg = HookEnv.config
                            val args = chain.args.toTypedArray()
                            if (args.size >= 2 && args[1] is Float) {
                                if (cfg.forbidPlayerLongClickAccelerate) {
                                    args[1] = 1.0f
                                    return@hook chain.proceed(args)
                                } else if (cfg.longPressSpeedPercent != 300) {
                                    args[1] = cfg.longPressSpeed
                                    return@hook chain.proceed(args)
                                }
                            }
                            chain.proceed()
                        }
                        HookEnv.logI("PlaybackSpeedHook: hooked ${cls.simpleName} ctor")
                    }
                }
            }
        }
    }
}
