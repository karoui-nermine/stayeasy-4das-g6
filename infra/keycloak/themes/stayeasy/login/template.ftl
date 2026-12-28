<#--
  Gabarit StayEasy des pages de connexion Keycloak (dérivé de base/login/template.ftl, Keycloak 26.8).
  Mise en page « carte postale » : formulaire à gauche (.se-panel), timbre/cachet/adresse à droite (.se-side).
  Sélecteur de langue visible (FR / EN) en haut de page.
  Les blocs Keycloak (header, form, info, socialProviders, show-username) et les identifiants
  utilisés par les scripts (kc-locale, kc-current-locale-link…) sont conservés.
-->
<#macro registrationLayout bodyClass="" displayInfo=false displayMessage=true displayRequiredFields=false>
<!DOCTYPE html>
<html class="${properties.kcHtmlClass!}"<#if realm.internationalizationEnabled> lang="${locale.currentLanguageTag}"</#if>>

<head>
    <meta charset="utf-8">
    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8" />
    <meta name="robots" content="noindex, nofollow">
    <meta name="viewport" content="width=device-width,initial-scale=1">
    <title>${msg("loginTitle",(realm.displayName!''))}</title>
    <link rel="icon" href="${url.resourcesPath}/img/logo.webp" />
    <#if properties.stylesCommon?has_content>
        <#list properties.stylesCommon?split(' ') as style>
            <link href="${url.resourcesCommonPath}/${style}" rel="stylesheet" />
        </#list>
    </#if>
    <#if properties.styles?has_content>
        <#list properties.styles?split(' ') as style>
            <link href="${url.resourcesPath}/${style}" rel="stylesheet" />
        </#list>
    </#if>
    <#if properties.scripts?has_content>
        <#list properties.scripts?split(' ') as script>
            <script src="${url.resourcesPath}/${script}" type="text/javascript"></script>
        </#list>
    </#if>
    <script type="importmap">
        { "imports": { "rfc4648": "${url.resourcesCommonPath}/vendor/rfc4648/rfc4648.js" } }
    </script>
    <script src="${url.resourcesPath}/js/menu-button-links.js" type="module"></script>
    <#if scripts??>
        <#list scripts as script>
            <script src="${script}" type="text/javascript"></script>
        </#list>
    </#if>
    <script type="module">
        <#outputformat "JavaScript">
        import { startSessionPolling } from ${(url.resourcesPath + "/js/authChecker.js")?c};

        startSessionPolling(${url.ssoLoginInOtherTabsUrl?c});
        </#outputformat>
    </script>
    <#if authenticationSession??>
        <script type="module">
            <#outputformat "JavaScript">
            import { checkAuthSession } from ${(url.resourcesPath + "/js/authChecker.js")?c};

            checkAuthSession(${authenticationSession.authSessionIdHash?c});
            </#outputformat>
        </script>
    </#if>
</head>

<body class="se-body se-postcard-page ${bodyClass}">
<div class="se-scene" aria-hidden="true"></div>

<div class="se-stage">

    <article class="se-card">
        <span class="se-tape" aria-hidden="true"></span>
                <div class="se-stamp" aria-hidden="true">
                    <div class="se-stamp-inner">
                        <span class="se-stamp-logo"></span>
                        <b>StayEasy</b>
                        <small>${msg("seStampLabel")}</small>
                        <em>0,750 TND</em>
                    </div>
                </div>

        <!-- ============ Recto gauche : le formulaire ============ -->
        <main class="se-panel">
            <#if realm.internationalizationEnabled && locale.supported?size gt 1>
                <nav class="se-lang" id="kc-locale" aria-label="${msg("languages")}">
                    <svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18"/></svg>
                    <#list locale.supported as l>
                        <a href="${l.url}" class="se-lang-opt<#if l.label == locale.current> is-active</#if>"<#if l.label == locale.current> aria-current="true"</#if>>${l.label}</a>
                    </#list>
                </nav>
            </#if>
            <header class="se-form-head">
                <#if !(auth?has_content && auth.showUsername() && !auth.showResetCredentials())>
                    <#assign seHeader><#nested "header"></#assign>
                    <h1 id="kc-page-title">${seHeader}</h1>
                    <#if seHeader?markup_string?trim == msg("loginAccountTitle")>
                        <p class="se-subtitle">${msg("seLoginSubtitle")}</p>
                    </#if>
                    <#if displayRequiredFields>
                        <p class="se-required"><span class="required">*</span> ${msg("requiredFields")}</p>
                    </#if>
                <#else>
                    <#nested "show-username">
                    <div id="kc-username" class="${properties.kcFormGroupClass!}">
                        <label id="kc-attempted-username">${auth.attemptedUsername}</label>
                        <a id="reset-login" href="${url.loginRestartFlowUrl}" aria-label="${msg("restartLoginTooltip")}">
                            <div class="kc-login-tooltip">
                                <i class="${properties.kcResetFlowIcon!}"></i>
                                <span class="kc-tooltip-text">${msg("restartLoginTooltip")}</span>
                            </div>
                        </a>
                    </div>
                </#if>
            </header>

            <div id="kc-content">
                <div id="kc-content-wrapper">
                    <#if displayMessage && message?has_content && (message.type != 'warning' || !isAppInitiatedAction??)>
                        <div class="se-alert se-alert-${message.type}" role="alert">
                            <span class="se-alert-ico">
                                <#if message.type = 'success'><svg viewBox="0 0 24 24"><path d="m5 12 4 4L19 7"/></svg>
                                <#elseif message.type = 'error'><svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M12 8v5m0 3v.5"/></svg>
                                <#else><svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M12 11v5m0-8v.5"/></svg></#if>
                            </span>
                            <span class="kc-feedback-text">${kcSanitize(message.summary)?no_esc}</span>
                        </div>
                    </#if>

                    <#nested "form">

                    <#if auth?has_content && auth.showTryAnotherWayLink()>
                        <form id="kc-select-try-another-way-form" action="${url.loginAction}" method="post">
                            <div class="${properties.kcFormGroupClass!}">
                                <input type="hidden" name="tryAnotherWay" value="on"/>
                                <a href="#" id="try-another-way"
                                   onclick="document.forms['kc-select-try-another-way-form'].submit();return false;">${msg("doTryAnotherWay")}</a>
                            </div>
                        </form>
                    </#if>

                    <#nested "socialProviders">

                    <#if displayInfo>
                        <div id="kc-info" class="se-info">
                            <div id="kc-info-wrapper">
                                <#nested "info">
                            </div>
                        </div>
                    </#if>
                </div>
            </div>
        </main>

        <!-- ============ Recto droit : timbre, cachet, adresse ============ -->
        <aside class="se-side" aria-hidden="true">
            <div class="se-side-top">
                <div class="se-postmark">
                    <svg viewBox="0 0 120 120" class="se-postmark-ring">
                        <defs><path id="se-arc" d="M60 60m-44 0a44 44 0 1 1 88 0a44 44 0 1 1-88 0"/></defs>
                        <circle cx="60" cy="60" r="54"/><circle cx="60" cy="60" r="34"/>
                        <text><textPath href="#se-arc" startOffset="4%">STAYEASY · TUNISIE · STAYEASY · TUNISIE ·</textPath></text>
                    </svg>
                    <span class="se-postmark-date"><b>${.now?string("dd.MM")}</b>${.now?string("yyyy")}</span>
                    <svg viewBox="0 0 140 60" class="se-waves"><path d="M0 12c12-8 23 8 35 0s23-8 35 0 23 8 35 0 23-8 35 0M0 30c12-8 23 8 35 0s23-8 35 0 23 8 35 0 23-8 35 0M0 48c12-8 23 8 35 0s23-8 35 0 23 8 35 0 23-8 35 0"/></svg>
                </div>
            </div>

            <div class="se-address">
                <span class="se-address-label">${msg("seTo")}</span>
                <p>${msg("seAddr1")}</p>
                <p>${msg("seAddr2")}</p>
                <p>${msg("seAddr3")}</p>
            </div>

        </aside>
    </article>

    <footer class="se-foot">
        <span><svg viewBox="0 0 24 24"><rect x="5" y="11" width="14" height="10" rx="2"/><path d="M8 11V7a4 4 0 0 1 8 0v4"/></svg>${msg("seSecureNote")}</span>
        <span>© 2026 StayEasy</span>
    </footer>
</div>
</body>
</html>
</#macro>
