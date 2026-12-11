package io.appetise.shopper.reactnative

import android.os.Handler
import android.os.Looper
import android.util.Log
import expo.modules.kotlin.exception.CodedException
import expo.modules.kotlin.exception.Exceptions
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import expo.modules.kotlin.records.Field
import expo.modules.kotlin.records.Record
import expo.modules.kotlin.records.Required
import io.appetise.shopper.Appetise
import io.appetise.shopper.AppetiseConfiguration
import io.appetise.shopper.AppetiseIngredient
import io.appetise.shopper.AppetiseRecipe
import io.appetise.shopper.AppetiseSubscription
import org.json.JSONArray
import org.json.JSONObject

class AppetiseShopperModule : Module() {
  /** Native subscriptions, touched only on the main thread. */
  private var readiness: AppetiseSubscription? = null
  private val events = mutableMapOf<String, AppetiseSubscription>()
  private val main = Handler(Looper.getMainLooper())

  override fun definition() = ModuleDefinition {
    Name("AppetiseShopper")

    // Every widget event arrives on `onWidgetEvent` with its name, so a new web event needs no
    // release of this module: JavaScript asks for it by name with `startObservingEvent`.
    Events("onReadinessChange", "onWidgetEvent")

    // Arguments are checked here, so bad input throws in JavaScript. The SDK calls then run on the
    // main thread in the order JavaScript made them.
    Function("configure") { record: ConfigurationRecord ->
      val context = appContext.reactContext ?: throw Exceptions.ReactContextLost()
      val configuration = record.configuration()
      onMain {
        Appetise.configure(context, configuration)
        // A readiness listener added before this call, or for an earlier configuration, waits on
        // a page that only `preload` loads.
        if (readiness != null) Appetise.preload()
      }
    }

    Function("preload") {
      onMain { Appetise.preload() }
    }

    AsyncFunction("getReadiness") {
      readiness()
    }.runOnQueue(Queues.MAIN)

    Function("open") { items: List<IngredientRecord>, externalRef: String? ->
      val ingredients = items.map { it.ingredient() }
      onActivity { Appetise.open(it, ingredients, externalRef) }
    }

    Function("openRecipe") { record: RecipeRecord ->
      val recipe = record.recipe()
      onActivity { Appetise.openRecipe(it, recipe) }
    }

    Function("close") {
      onMain { Appetise.close() }
    }

    // JavaScript counts its listeners and calls these on the first and the last for each name.
    Function("startObservingEvent") { name: String ->
      onMain {
        if (name in events) return@onMain
        events[name] = Appetise.on(name) { payload ->
          sendEvent("onWidgetEvent", mapOf("name" to name, "payload" to plain(payload)))
        }
      }
    }

    Function("stopObservingEvent") { name: String ->
      onMain { events.remove(name)?.cancel() }
    }

    OnStartObserving("onReadinessChange") {
      onMain {
        if (readiness != null) return@onMain
        readiness = Appetise.onReadinessChange { sendEvent("onReadinessChange", readiness()) }
      }
    }

    OnStopObserving("onReadinessChange") {
      onMain {
        readiness?.cancel()
        readiness = null
      }
    }

    // A JavaScript reload makes a new module; the old one's listeners must stop.
    OnDestroy {
      onMain {
        readiness?.cancel()
        readiness = null
        events.values.forEach { it.cancel() }
        events.clear()
      }
    }
  }

  private fun readiness(): Map<String, Any?> =
    mapOf("isReady" to Appetise.isReady, "notReadyReason" to Appetise.notReadyReason?.wire)

  /** Opens from the current screen. With none, as when the app is in the background, it does nothing. */
  private fun onActivity(open: (android.app.Activity) -> Unit) = onMain {
    val activity = appContext.currentActivity
    if (activity == null) Log.w(TAG, "open ignored: no current activity.") else open(activity)
  }

  /**
   * Runs an SDK call on the main thread, in the order JavaScript made it. JavaScript has already
   * returned, so a failure is logged rather than left to crash the app.
   */
  private fun onMain(call: () -> Unit) {
    main.post {
      try {
        call()
      } catch (error: Exception) {
        Log.e(TAG, "Appetise call failed", error)
      }
    }
  }

  private companion object {
    const val TAG = "AppetiseShopper"
  }
}

/** The SDK keeps nested payload values as `org.json` types, which Expo can't send. */
private fun plain(value: Any?): Any? = when (value) {
  is Map<*, *> -> value.entries.associate { (key, item) -> key.toString() to plain(item) }
  is JSONObject -> value.keys().asSequence().associateWith { plain(value.opt(it)) }
  is JSONArray -> List(value.length()) { plain(value.opt(it)) }
  JSONObject.NULL -> null
  else -> value
}

class InvalidInputException(message: String) : CodedException(message)

class ConfigurationRecord : Record {
  @Field @Required val partner: String = ""
  @Field val countryCode: String? = null
  @Field val apiBase: String? = null
  @Field val hostedPage: String? = null
  @Field val debug: Boolean = false

  fun configuration(): AppetiseConfiguration {
    val configuration = AppetiseConfiguration(
      partner = partner,
      countryCode = countryCode,
      apiBase = apiBase,
      debug = debug,
      framework = "react-native",
    )
    return hostedPage?.let { configuration.copy(hostedPage = it) } ?: configuration
  }
}

/** `{ raw }` or `{ name, quantity?, unit? }`. */
class IngredientRecord : Record {
  @Field val raw: String? = null
  @Field val name: String? = null
  @Field val quantity: Double? = null
  @Field val unit: String? = null

  fun ingredient(): AppetiseIngredient = when {
    // NaN or infinity would fail the SDK's JSON encoding on the main thread, out of JavaScript's reach.
    quantity?.isFinite() == false -> throw InvalidInputException("An ingredient's `quantity` must be a finite number.")
    raw != null && name == null && quantity == null && unit == null -> AppetiseIngredient.Raw(raw)
    raw == null && name != null -> AppetiseIngredient.Named(name, quantity, unit)
    else -> throw InvalidInputException(
      "An ingredient needs either `raw` alone, or `name` with optional `quantity` and `unit`.",
    )
  }
}

/** `{ name, ingredients, externalRef, servings?, imageUrl? }` or `{ text, externalRef, name? }`. */
class RecipeRecord : Record {
  @Field @Required val externalRef: String = ""
  @Field val name: String? = null
  @Field val ingredients: List<IngredientRecord>? = null
  @Field val servings: Int? = null
  @Field val imageUrl: String? = null
  @Field val text: String? = null

  fun recipe(): AppetiseRecipe {
    if (text != null) {
      if (ingredients != null || servings != null || imageUrl != null) {
        throw InvalidInputException("A text recipe takes only `text`, `externalRef` and an optional `name`.")
      }
      return AppetiseRecipe.Text(text, externalRef, name)
    }
    if (name == null || ingredients == null) {
      throw InvalidInputException("A recipe needs `name` and `ingredients`, or `text`.")
    }
    return AppetiseRecipe.Params(name, ingredients.map { it.ingredient() }, externalRef, servings, imageUrl)
  }
}
