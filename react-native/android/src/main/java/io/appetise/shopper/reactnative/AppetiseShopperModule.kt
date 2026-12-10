package io.appetise.shopper.reactnative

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

class ConfigurationRecord : Record {
  @Field @Required val partner: String = ""
  @Field val countryCode: String? = null
  @Field val apiBase: String? = null
  @Field val hostedPage: String? = null
  @Field val debug: Boolean = false
}

class AppetiseShopperModule : Module() {
  override fun definition() = ModuleDefinition {
    Name("AppetiseShopper")

    AsyncFunction("configure") { record: ConfigurationRecord ->
      val context = appContext.reactContext ?: throw Exceptions.ReactContextLost()
      var configuration = AppetiseConfiguration(
        partner = record.partner,
        countryCode = record.countryCode,
        apiBase = record.apiBase,
        debug = record.debug,
        framework = "react-native",
      )
      record.hostedPage?.let { configuration = configuration.copy(hostedPage = it) }
      Appetise.configure(context, configuration)
    }.runOnQueue(Queues.MAIN)

    AsyncFunction("preload") {
      Appetise.preload()
    }.runOnQueue(Queues.MAIN)

    AsyncFunction("open") { raw: List<String> ->
      val activity = appContext.currentActivity ?: throw Exceptions.MissingActivity()
      Appetise.open(activity, raw.map { AppetiseIngredient.Raw(it) })
    }.runOnQueue(Queues.MAIN)
  }
}
