(() => {
  renderShell('settings');
  if (!document.getElementById('pageRoot')) return;

  const theme = document.getElementById('accountTheme');
  const language = document.getElementById('accountLanguage');
  const syncPreferences = () => {
    theme.value = MinitAITheme.theme;
    language.value = MinitAILang.lang;
    document.title = `${t('account.title')} · MinitAI`;
    document.querySelectorAll('.account-settings__status[data-message]').forEach((status) => {
      status.textContent = t(status.dataset.message);
    });
  };
  theme.addEventListener('change', () => MinitAITheme.setTheme(theme.value));
  language.addEventListener('change', () => MinitAILang.setLang(language.value));
  window.addEventListener('minitai:themechange', syncPreferences);
  window.addEventListener('minitai:langchange', syncPreferences);
  syncPreferences();

  const focusPreferences = () => {
    if (location.hash === '#preferences') document.getElementById('preferences').focus();
  };
  window.addEventListener('hashchange', focusPreferences);
  window.addEventListener('DOMContentLoaded', focusPreferences);
  if (MinitAI.isGuest()) return;

  const user = MinitAI.user;
  const profile = document.getElementById('accountProfile');
  const security = document.getElementById('accountSecurity');
  const photoForm = document.getElementById('photoForm');
  const passwordForm = document.getElementById('passwordForm');
  const fileInput = document.getElementById('profilePhoto');
  const removePhoto = document.getElementById('removePhoto');
  const photoPassword = document.getElementById('photoPassword');
  const currentPassword = document.getElementById('currentPassword');
  const newPassword = document.getElementById('newPassword');
  const confirmPassword = document.getElementById('confirmPassword');

  document.getElementById('accountName').textContent = user.name;
  document.getElementById('accountUsername').textContent = `@${user.username}`;
  document.getElementById('accountAvatar').innerHTML = profileAvatar(user, 'settingsAvatar');
  const avatar = document.getElementById('settingsAvatar');
  const showPhoto = (photo) => {
    renderProfileAvatar(avatar, photo);
    removePhoto.hidden = !photo;
  };
  showPhoto(user.profilePhoto);
  profile.hidden = false;
  security.hidden = false;

  window.addEventListener('storage', (event) => {
    if (event.key === 'minitai.user') showPhoto(MinitAI.user.profilePhoto);
  });

  function showStatus(form, message, error = false) {
    const status = form.querySelector('.account-settings__status');
    status.dataset.message = message;
    status.classList.toggle('is-error', error);
    status.textContent = t(message);
  }

  async function saveAccount(form, field, payload, onSaved) {
    const buttons = form.querySelectorAll('button');
    buttons.forEach((button) => { button.disabled = true; });
    showStatus(form, 'account.saving');
    try {
      const data = await payload();
      if (!data) {
        showStatus(form, 'account.invalidPhoto', true);
        return;
      }
      const res = await fetch(`${MinitAIDepts.API}/api/account/${field}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: user.username, ...data }),
      });
      if (!res.ok) {
        const message = res.status === 401 ? 'account.invalidCurrent'
          : res.status === 400 && field === 'photo' ? 'account.invalidPhoto'
          : res.status === 400 ? 'account.passwordHint' : 'account.saveError';
        showStatus(form, message, true);
        return;
      }
      form.reset();
      onSaved(data);
    } catch {
      showStatus(form, 'account.saveError', true);
    } finally {
      buttons.forEach((button) => { button.disabled = false; });
    }
  }

  async function preparePhoto(file) {
    if (!file || file.size > 5 * 1024 * 1024 || !/^image\/(jpeg|png|webp)$/.test(file.type)) return null;
    let image;
    try {
      image = await createImageBitmap(file);
      const size = Math.min(image.width, image.height);
      const canvas = document.createElement('canvas');
      canvas.width = canvas.height = 256;
      const context = canvas.getContext('2d');
      context.fillStyle = getComputedStyle(avatar).backgroundColor;
      context.fillRect(0, 0, 256, 256);
      context.drawImage(image, (image.width - size) / 2, (image.height - size) / 2, size, size, 0, 0, 256, 256);
      return canvas.toDataURL('image/jpeg', 0.8);
    } catch {
      return null;
    } finally {
      image?.close();
    }
  }

  photoForm.addEventListener('submit', (event) => {
    event.preventDefault();
    const removing = event.submitter === removePhoto;
    const password = photoPassword.value;
    const file = fileInput.files[0];
    saveAccount(photoForm, 'photo', async () => {
      const profilePhoto = removing ? '' : await preparePhoto(file);
      return profilePhoto === null ? null : { currentPassword: password, profilePhoto };
    }, ({ profilePhoto }) => {
      MinitAI.setProfilePhoto(user.username, profilePhoto);
      showPhoto(profilePhoto);
      showStatus(photoForm, removing ? 'account.photoRemoved' : 'account.photoSaved');
    });
  });

  passwordForm.addEventListener('submit', (event) => {
    event.preventDefault();
    if (newPassword.value !== confirmPassword.value) {
      showStatus(passwordForm, 'account.passwordMismatch', true);
      confirmPassword.focus();
      return;
    }
    if (newPassword.value.trim().length < 6 || newPassword.value === currentPassword.value) {
      showStatus(passwordForm, 'account.passwordHint', true);
      newPassword.focus();
      return;
    }
    saveAccount(passwordForm, 'password', () => ({
      currentPassword: currentPassword.value,
      newPassword: newPassword.value,
    }), () => showStatus(passwordForm, 'account.passwordSaved'));
  });
})();
