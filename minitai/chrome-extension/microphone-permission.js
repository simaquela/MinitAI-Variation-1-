const MICROPHONE_COPY = {
  en: {
    title: 'Allow microphone access for MinitAI',
    request: 'Choose Allow in the Chrome prompt. You can start recording from the side panel afterward.',
    dismissed: 'Chrome is still waiting for microphone permission. Try again to reopen the prompt.',
    blocked: 'Chrome has blocked the microphone for MinitAI. Open its site settings, set Microphone to Allow, then try again here.',
    failed: 'MinitAI could not access the microphone. Check that a microphone is connected and Chrome can use it, then try again.',
    granted: 'Microphone access granted. Return to your meeting to start recording.',
    settings: 'Open MinitAI site settings',
    retry: 'Try again',
  },
  ms: {
    title: 'Benarkan akses mikrofon untuk MinitAI',
    request: 'Pilih Benarkan dalam gesaan Chrome. Anda boleh mula merakam dari panel sisi selepas itu.',
    dismissed: 'Chrome masih memerlukan kebenaran mikrofon. Cuba lagi untuk membuka semula gesaan.',
    blocked: 'Chrome telah menyekat mikrofon untuk MinitAI. Buka tetapan tapaknya, tetapkan Mikrofon kepada Benarkan, kemudian cuba lagi di sini.',
    failed: 'MinitAI tidak dapat mengakses mikrofon. Pastikan mikrofon disambungkan dan Chrome boleh menggunakannya, kemudian cuba lagi.',
    granted: 'Akses mikrofon dibenarkan. Kembali ke mesyuarat anda untuk mula merakam.',
    settings: 'Buka tetapan tapak MinitAI',
    retry: 'Cuba lagi',
  },
  zh: {
    title: '允许 MinitAI 使用麦克风',
    request: '在 Chrome 提示中选择“允许”，之后即可从侧边栏开始录制。',
    dismissed: 'Chrome 仍需要麦克风权限。请重试以重新打开提示。',
    blocked: 'Chrome 已阻止 MinitAI 使用麦克风。请打开网站设置，将麦克风设置为“允许”，然后回到此处重试。',
    failed: 'MinitAI 无法访问麦克风。请确认麦克风已连接且 Chrome 可以使用，然后重试。',
    granted: '已获得麦克风权限，请返回会议开始录制。',
    settings: '打开 MinitAI 网站设置',
    retry: '重试',
  },
};

const requestedLanguage = new URLSearchParams(location.search).get('lang');
const language = requestedLanguage === 'zh' || requestedLanguage === 'ms' ? requestedLanguage : 'en';
const copy = MICROPHONE_COPY[language];
const statusText = document.getElementById('micPermissionStatus');
const retryButton = document.getElementById('micPermissionRetry');
const settingsButton = document.getElementById('micPermissionSettings');
document.documentElement.lang = language;
document.title = copy.title;
document.getElementById('micPermissionTitle').textContent = copy.title;
retryButton.textContent = copy.retry;
settingsButton.textContent = copy.settings;

async function requestMicrophonePermission() {
  statusText.textContent = copy.request;
  retryButton.hidden = true;
  settingsButton.hidden = true;
  try {
    const microphone = await openRecordingMicrophone();
    microphone.getTracks().forEach(track => track.stop());
  } catch (error) {
    const state = await microphonePermissionState();
    const blocked = state === 'denied';
    let message = copy.failed;
    if (blocked) message = copy.blocked;
    else if (state === 'prompt' && error?.name === 'NotAllowedError') message = copy.dismissed;
    statusText.textContent = message;
    settingsButton.hidden = !blocked;
    retryButton.hidden = false;
    return;
  }
  statusText.textContent = copy.granted;
  const tab = await chrome.tabs.getCurrent().catch(() => null);
  if (tab?.active && Number.isInteger(tab.openerTabId)) {
    await chrome.tabs.update(tab.openerTabId, { active: true }).catch(() => {});
  }
  if (Number.isInteger(tab?.id)) await chrome.tabs.remove(tab.id).catch(() => {});
}

settingsButton.addEventListener('click', () => {
  const site = encodeURIComponent(location.origin);
  chrome.tabs.create({ url: 'chrome://settings/content/siteDetails?site=' + site }).catch(() => {
    statusText.textContent = copy.failed;
  });
});
retryButton.addEventListener('click', requestMicrophonePermission);
requestMicrophonePermission();
