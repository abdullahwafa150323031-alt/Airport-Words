(() => {
  const read = (key, fallback) => {
    try {
      return JSON.parse(localStorage.getItem(key)) ?? fallback;
    } catch (_) {
      return fallback;
    }
  };

  window.backupResult = (ok, message) => {
    const note = document.getElementById('note');
    if (note) note.textContent = message;
  };

  window.restoreBackup = raw => {
    try {
      if (typeof raw !== 'string' || raw.length > 20000000)
        throw new Error('حجم الملف غير صالح');

      const data = JSON.parse(raw);
      if (data.app !== 'Faheem' || data.version !== 1 ||
          !Array.isArray(data.chats))
        throw new Error('ملف النسخة غير صالح');

      const chats = data.chats.slice(0, 200).map(chat => {
        if (!chat || !Array.isArray(chat.msgs))
          throw new Error('بيانات محادثة غير صالحة');

        return {
          title: String(chat.title || 'محادثة').slice(0, 100),
          msgs: chat.msgs.slice(0, 1000).map(msg => {
            if (!msg || !['user','model'].includes(msg.role))
              throw new Error('رسالة غير صالحة');
            return {
              role: msg.role,
              text: String(msg.text || '').slice(0, 100000)
            };
          })
        };
      });

      const existing = read('fh_chats', []);
      const combined = [...chats, ...existing];
      const unique = [];
      const seen = new Set();

      for (const chat of combined) {
        const key = JSON.stringify(chat);
        if (!seen.has(key)) {
          seen.add(key);
          unique.push(chat);
        }
      }

      localStorage.setItem('fh_chats', JSON.stringify(unique.slice(0,200)));

      const cfg = read('fh_cfg', {});
      if (data.profile && typeof data.profile.name === 'string')
        cfg.name = data.profile.name.slice(0,20);
      localStorage.setItem('fh_cfg', JSON.stringify(cfg));

      backupResult(true, 'تمت الاستعادة');
      setTimeout(() => location.reload(), 1000);
    } catch (e) {
      backupResult(false, e.message || 'فشلت الاستعادة');
    }
  };

  function addBackupButtons() {
    const side = document.getElementById('side');
    if (!side || !side.classList.contains('open')) return;
    if (side.querySelector('.backup-actions')) return;

    const area = document.createElement('div');
    area.className = 'backup-actions';

    const exportButton = document.createElement('button');
    exportButton.textContent = 'حفظ نسخة احتياطية';
    exportButton.onclick = () => {
      const cfg = read('fh_cfg', {});
      const data = {
        app:'Faheem',
        version:1,
        exportedAt:new Date().toISOString(),
        profile:{name:cfg.name || ''},
        chats:read('fh_chats',[])
      };
      if (window.A && A.saveBackup)
        A.saveBackup(JSON.stringify(data));
      else
        backupResult(false,'خدمة الملفات غير متاحة');
    };

    const importButton = document.createElement('button');
    importButton.textContent = 'استعادة نسخة احتياطية';
    importButton.onclick = () => {
      if (window.A && A.loadBackup) A.loadBackup();
      else backupResult(false,'خدمة الملفات غير متاحة');
    };

    area.append(exportButton,importButton);
    side.appendChild(area);
  }

  const side = document.getElementById('side');
  if (side) {
    new MutationObserver(addBackupButtons).observe(side,{
      childList:true,
      attributes:true,
      attributeFilter:['class']
    });
  }
})();
