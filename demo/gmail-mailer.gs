// Sends DevPilot's emails from your own Gmail account. Runs at https://script.google.com as a web app.
// save-key.ps1 gmail copies this file with SECRET filled in. Never share the filled-in copy.
const SECRET = 'PUT-SECRET-HERE'

function doPost(event) {
  const mail = JSON.parse(event.postData.contents)
  if (SECRET.length < 32 || mail.secret !== SECRET) return answer({ sent: false, error: 'wrong secret' })
  // Exactly one receiver for each email.
  if (/[\s,;"<>]/.test(mail.to)) return answer({ sent: false, error: 'wrong address' })
  const message = { to: mail.to, subject: mail.subject, body: mail.text, name: 'DevPilot' }
  if (mail.replyTo) message.replyTo = mail.replyTo
  try {
    MailApp.sendEmail(message)
    return answer({ sent: true })
  } catch (error) {
    return answer({ sent: false, error: String(error) })
  }
}

function answer(result) {
  return ContentService.createTextOutput(JSON.stringify(result)).setMimeType(ContentService.MimeType.JSON)
}

// Run this once with the Run button, so that Google asks for permission to send emails.
function allow() {
  console.log('Emails left today: ' + MailApp.getRemainingDailyQuota())
}
