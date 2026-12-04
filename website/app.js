(function () {
  var dialog = document.getElementById("screen-dialog");
  var dialogImg = document.getElementById("lightbox-img");
  var dialogTitle = document.getElementById("lightbox-title");
  var closeBtn = document.getElementById("lightbox-close");
  var lastTrigger = null;

  if (dialog && dialogImg && dialogTitle && closeBtn && typeof dialog.showModal === "function") {
    document.querySelectorAll(".screen-trigger").forEach(function (btn) {
      btn.addEventListener("click", function () {
        lastTrigger = btn;
        dialogImg.src = btn.dataset.src || "";
        dialogImg.alt = btn.dataset.alt || "";
        dialogTitle.textContent = btn.dataset.title || "";
        dialog.showModal();
      });
    });

    closeBtn.addEventListener("click", function () {
      dialog.close();
    });

    dialog.addEventListener("click", function (ev) {
      if (ev.target === dialog) {
        dialog.close();
      }
    });

    dialog.addEventListener("close", function () {
      if (lastTrigger && typeof lastTrigger.focus === "function") {
        lastTrigger.focus();
      }
    });
  }

  var copyBtn = document.getElementById("copy-sha256");
  var shaEl = document.getElementById("apk-sha256");
  var copyStatus = document.getElementById("copy-status");
  if (copyBtn && shaEl && navigator.clipboard) {
    copyBtn.addEventListener("click", function () {
      var text = (shaEl.textContent || "").trim();
      navigator.clipboard.writeText(text).then(function () {
        if (copyStatus) copyStatus.textContent = "SHA-256 copied";
        copyBtn.textContent = "Copied";
        setTimeout(function () {
          copyBtn.textContent = "Copy SHA-256";
          if (copyStatus) copyStatus.textContent = "";
        }, 2200);
      });
    });
  }

  var platformNote = document.getElementById("platform-note");
  if (platformNote && !/Android/i.test(navigator.userAgent || "")) {
    platformNote.hidden = false;
  }
})();
