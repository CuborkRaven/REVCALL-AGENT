package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.RevCallUploader
import com.example.data.UploadResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("RevCall Agent", appName)
  }

  @Test
  fun `parseServerResponse maps 200 401 402 and 503 status codes`() {
    val ok = RevCallUploader.parseServerResponse(
      statusCode = 200,
      isOk = true,
      statusMessage = "OK",
      rawText = """{"status":"ok"}"""
    )
    assertTrue(ok is UploadResult.Success)
    assertEquals("Рабочий • Оценен ИИ", (ok as UploadResult.Success).message)

    val ignored = RevCallUploader.parseServerResponse(
      statusCode = 200,
      isOk = true,
      statusMessage = "OK",
      rawText = """{"success":true,"ignored":true,"reason":"Личный разговор"}"""
    )
    assertTrue(ignored is UploadResult.Ignored)
    assertEquals("Личный разговор", (ignored as UploadResult.Ignored).reason)

    val err401 = RevCallUploader.parseServerResponse(401, false, "Unauthorized", "")
    assertTrue(err401 is UploadResult.FatalError)
    assertEquals(
      "Неверный API-ключ или аккаунт отключен",
      (err401 as UploadResult.FatalError).errorMessage
    )

    val err402 = RevCallUploader.parseServerResponse(402, false, "Payment Required", "")
    assertTrue(err402 is UploadResult.FatalError)
    assertEquals(
      "Лимит звонков по тарифу исчерпан",
      (err402 as UploadResult.FatalError).errorMessage
    )

    val err503 = RevCallUploader.parseServerResponse(503, false, "Service Unavailable", "Server overloaded")
    assertTrue(err503 is UploadResult.RetryableError)
    assertTrue((err503 as UploadResult.RetryableError).errorMessage.contains("503"))
  }

  @Test
  fun `parseServerResponse handles 404 non-json safely with first 120 chars`() {
    val longHtml = "<!DOCTYPE html><html><head><title>404 Not Found</title></head><body>The page could not be found on Vercel deployment edge server extra trailing text</body></html>"
    val result404 = RevCallUploader.parseServerResponse(
      statusCode = 404,
      isOk = false,
      statusMessage = "Not Found",
      rawText = longHtml
    )
    assertTrue(result404 is UploadResult.FatalError)
    assertEquals("HTTP 404: ${longHtml.take(120)}", (result404 as UploadResult.FatalError).errorMessage)
  }
}
