<!doctype html>
<html lang="fr">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>StayEasy</title>
  <style>
    body{margin:0;min-height:100vh;display:grid;place-items:center;background:linear-gradient(135deg,#2a1440,#4a2766 55%,#0a9c9e);font-family:system-ui,sans-serif;color:#2a1440}
    main{background:#fffdf8;border-radius:16px;padding:36px 40px;max-width:420px;box-shadow:0 24px 60px #0005}
    h1{margin:0 0 10px;font-size:24px} p{margin:0 0 20px;line-height:1.5;color:#5d5068}
    a{color:#4a2766;font-weight:700} a.main{display:block;text-align:center;padding:13px;border-radius:10px;background:#4a2766;color:#fff;text-decoration:none;margin-bottom:16px}
  </style>
</head>
<body>
<main>
  <h1>StayEasy</h1>
  <p id="message">Ouverture de la connexion…</p>
  <a class="main" href="http://localhost:3000/?connexion=keycloak">Se connecter à StayEasy</a>
  <a href="/admin/">Console d’administration Keycloak</a>
</main>
<script>
  // Le site prépare la connexion (state, PKCE) puis affiche la page de connexion Keycloak du realm stayeasy.
  // Sans réponse en 3 secondes (démarrage de Docker), la page réessaie toute seule.
  function ouvrir(essai) {
    var controle = new AbortController();
    var delai = setTimeout(function () { controle.abort(); }, 3000);
    fetch("http://localhost:3000/", { mode: "no-cors", cache: "no-store", signal: controle.signal })
      .then(function () { location.replace("http://localhost:3000/?connexion=keycloak"); })
      .catch(function () {
        clearTimeout(delai);
        if (essai >= 3) document.getElementById("message").textContent = "Le site StayEasy (port 3000) ne répond pas encore. Nouvel essai en cours…";
        setTimeout(function () { ouvrir(essai + 1); }, 2000);
      });
  }
  ouvrir(1);
</script>
</body>
</html>
