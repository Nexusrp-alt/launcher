#include <GLES2/gl2.h>

#include "../main.h"

#include "../vendor/armhook/patch.h"

#include "game.h"

#include "../net/netgame.h"

#include "../gui/gui.h"

#include "Textures/TextureDatabase.h"

#include "Textures/TextureDatabaseEntry.h"

#include "Textures/TextureDatabaseRuntime.h"

#include "Scene.h"

#include "sprite2d.h"

#include "Entity/PlayerPedGta.h"

#include "Pools.h"

#include "java/jniutil.h"

#include "game/Models/ModelInfo.h"

#include "MatrixLink.h"

#include "MatrixLinkList.h"

#include "game/Collision/Collision.h"

#include "TxdStore.h"

#include "util/CUtil.h"

#include "Coronas.h"

#include "multitouch.h"

#include "Streaming.h"

#include "References.h"

#include "VisibilityPlugins.h"

#include "game/Animation/AnimManager.h"

#include "FileLoader.h"

#include "Renderer.h"

#include "CrossHair.h"

#include "World.h"

#include "util.h"

#include "Mobile/MobileMenu/MobileMenu.h"

#include "../settings.h"

#include "../diag.h"

#include "../gui/samp_widgets/chat.h"



extern UI* pUI;
// Dialogo Java (login/menus) aberto: definido em java/jniutil.cpp.
extern bool g_bNexusJavaDialogVisible;

extern CGame* pGame;

extern CNetGame *pNetGame;

extern CSettings* pSettings;

extern Chat* pChat;

extern MaterialTextGenerator* pMaterialTextGenerator;

extern "C" void CheckWannaOpenMap();
extern "C" void TriggerOpenMap();



uint8_t byteInternalPlayer = 0;

CPedGTA* dwCurPlayerActor = 0;

uint8_t byteCurPlayer = 0;

uint8_t byteCurDriver = 0;



extern "C" uintptr_t get_lib()

{

    return g_libGTASA;

}

// 0.3.7

PLAYERID FindPlayerIDFromGtaPtr(CEntityGTA* pEntity)

{

    if (pEntity == nullptr) return INVALID_PLAYER_ID;



    CPlayerPool* pPlayerPool = pNetGame->GetPlayerPool();

    CVehiclePool* pVehiclePool = pNetGame->GetVehiclePool();



    PLAYERID PlayerID = pPlayerPool->FindRemotePlayerIDFromGtaPtr((CPedGTA*)pEntity);

    if (PlayerID != INVALID_PLAYER_ID) return PlayerID;



    VEHICLEID VehicleID = pVehiclePool->FindIDFromGtaPtr((CVehicleGTA*)pEntity);

    if (VehicleID != INVALID_VEHICLE_ID)

    {

        for (PLAYERID i = 0; i < MAX_PLAYERS; i++)

        {

            CRemotePlayer* pRemotePlayer = pPlayerPool->GetAt(i);

            if (pRemotePlayer && pRemotePlayer->CurrentVehicleID() == VehicleID) {

                return i;

            }

        }

    }



    return INVALID_PLAYER_ID;

}

// 0.3.7

PLAYERID FindActorIDFromGtaPtr(CPedGTA* pPed)

{

    if (pPed) {

        return pNetGame->GetActorPool()->FindIDFromGtaPtr(pPed);

    }



    return INVALID_PLAYER_ID;

}



/* =============================================================================== */



void RenderEffects() {

//	RenderEffects();

    CHook::CallFunction<void>(g_libGTASA + (VER_x32 ? 0x0059DA40 + 1 : 0x6C1D6C));

    CHook::CallFunction<void>(g_libGTASA + (VER_x32 ? 0x005BE914 + 1 : 0x6E2FB4));

//    CRopes::Render();

//    CGlass::Render();

    CHook::CallFunction<void>(g_libGTASA + (VER_x32 ? 0x005A6BC8 + 1 : 0x6CA5D0));

    CVisibilityPlugins::RenderReallyDrawLastObjects();

    CCoronas::Render();



    // FIXME

    CCamera& TheCamera = *reinterpret_cast<CCamera*>(g_libGTASA + (VER_x32 ? 0x00951FA8 : 0xBBA8D0));

    auto g_fx = *(uintptr_t *) (g_libGTASA + (VER_x32 ? 0x00820520 : 0xA062A8));

    CHook::CallFunction<void>(g_libGTASA + (VER_x32 ? 0x00363DF0 + 1 : 0x433F54), &g_fx, TheCamera.m_pRwCamera, false);



    CHook::CallFunction<void>(g_libGTASA + (VER_x32 ? 0x005CBBAC + 1 : 0x6F054C));

    CHook::CallFunction<void>(g_libGTASA + (VER_x32 ? 0x0059BF84 + 1 : 0x6C0268));



    //CClouds - hmm

    CHook::CallFunction<void>(g_libGTASA + (VER_x32 ? 0x005A1C38 + 1 : 0x6C552C));

    //   CClouds::VolumetricCloudsRender();

////    if (CHeli::NumberOfSearchLights || CTheScripts::NumberOfScriptSearchLights) {

////        CHeli::Pre_SearchLightCone();

////        CHeli::RenderAllHeliSearchLights();

////        CTheScripts::RenderAllSearchLights();

////        CHeli::Post_SearchLightCone();

////    }

    CHook::CallFunction<void>(g_libGTASA + (VER_x32 ? 0x005E3390 + 1 : 0x708DF0));

////    if (CReplay::Mode != MODE_PLAYBACK && !CPad::GetPad(0)->DisablePlayerControls) {

////        FindPlayerPed()->DrawTriangleForMouseRecruitPed();

////    }

    CHook::CallFunction<void>(g_libGTASA + (VER_x32 ? 0x005C0B14 + 1 : 0x6E50CC));

//    //CVehicleRecording::Render();

    CHook::CallFunction<void>(g_libGTASA + (VER_x32 ? 0x005B19D0 + 1 : 0x6D6068));

//    //CRenderer::RenderFirstPersonVehicle();

    CHook::CallFunction<void>(g_libGTASA + (VER_x32 ? 0x005B5F78 + 1 : 0x6DA2B8));



    //DebugModules::Render3D();

}



extern CJavaWrapper *pJavaWrapper;

extern "C" bool IsClassicHudMode();



void ShowHud()

{

    if (Diag_IsNoWeaponHud()) return;

    if (!pNetGame || !pGame) return;

    CPlayerPool *pPlayerPool = pNetGame->GetPlayerPool();

    if (!pPlayerPool) return;

    CPlayerPed *pPed = pGame->FindPlayerPed();

    if (!pPed) return;

    CWeapon *pWeapon = pPed->GetCurrentWeaponSlot();

    if (!pWeapon) return;



    if (IsClassicHudMode())

    {

        pGame->DisplayHUD(true);

        return;

    }



    if (!pJavaWrapper) return;

    // v1.19 (FPS): DisplayHUD a cada frame era chamada nativa
    // desnecessaria 60x/s; reaplica a cada 30 frames (se o GTA
    // religar o HUD classico, ele some de novo em meio segundo).
    {
        static int s_frameHud = 0;
        if ((s_frameHud++ % 30) == 0) pGame->DisplayHUD(false);
    }

    // v1.16 (FPS): ShowHud roda a cada frame e chamava o Java (JNI +
    // redesenho de TextViews) 60x por segundo mesmo sem nada mudar.
    // Agora so chama quando algum valor muda de verdade -- vida, colete,
    // arma, municao, dinheiro etc. continuam instantaneos.
    {
        static int s_ultimos[11] = {0};
        static bool s_temUltimos = false;
        int valores[11] = {
            (int)pPed->GetHealth(),
            (int)pPed->GetArmour(),
            (int)pWeapon->dwType,
            (int)pWeapon->dwAmmoInClip,
            (int)pWeapon->dwAmmo,
            (int)pGame->GetLocalMoney(),
            (int)pGame->GetWantedLevel(),
            pUI ? pUI->GetEat() : 0,
            pUI ? pUI->GetDrink() : 0,
            pUI ? pUI->GetBankMoney() : 0,
            (int)pPlayerPool->GetLocalPlayerID()
        };
        bool mudou = !s_temUltimos;
        for (int i = 0; i < 11; i++)
            if (valores[i] != s_ultimos[i]) mudou = true;
        if (mudou) {
            for (int i = 0; i < 11; i++) s_ultimos[i] = valores[i];
            s_temUltimos = true;
            pJavaWrapper->UpdateHudInfo(
                    valores[0], valores[1], valores[2], valores[3],
                    valores[4], valores[5], valores[6], valores[7],
                    valores[8], valores[9], valores[10]);
        }
    }

    *(uint8_t*)(g_libGTASA + (VER_x32 ? 0x00819D88 + 1 : 0x009ff3A8)) = 0;

}

#include "Widgets/WidgetGta.h"

#include "Widgets/TouchInterface.h"

/*void InitRadarWidget() {

    if(!CGtaWidgets::m_pWidgets[WidgetIDs::WIDGET_RADAR]) {

        CGtaWidgets::m_pWidgets[WidgetIDs::WIDGET_RADAR] = new CWidgetGta();

        CGtaWidgets::m_pWidgets[WidgetIDs::WIDGET_RADAR]->SetEnabled(true);

        CGtaWidgets::m_pWidgets[WidgetIDs::WIDGET_RADAR]->SetTexture("radar");

    }

}*/

// 0.3.7

extern "C" void SwitchNextWeapon()

{

    CPlayerPed* pPlayer = pGame->FindPlayerPed();

    if (!pPlayer || !pPlayer->m_pPed) return;



    int currentSlot = pPlayer->m_pPed->m_nActiveWeaponSlot;

    int nextSlot = currentSlot;



    // Cycle through slots to find the next valid weapon

    for (int i = 0; i < 13; i++)

    {

        nextSlot = (nextSlot + 1) % 13;

        // Slot 0 is always valid (Empty/Fist). Other slots need a valid weapon type and ammo.

        if (nextSlot == 0 || (pPlayer->m_pPed->m_aWeapons[nextSlot].dwType != 0 && pPlayer->m_pPed->m_aWeapons[nextSlot].dwAmmo > 0))

        {

            pPlayer->SetArmedWeapon(pPlayer->m_pPed->m_aWeapons[nextSlot].dwType, false);

            return;

        }

    }

}









#include <time.h>

#include <stdio.h>

#include <algorithm>

#include <android/log.h>



static void UpdatePerfTracking()

{

    if (Diag_IsNoPerfLogger()) return;

    static const int MAX_SAMPLES = 600;

    static float s_frameTimes[MAX_SAMPLES];

    static int s_sampleCount = 0;

    static uint64_t s_lastFrameNs = 0;

    static uint64_t s_lastReportNs = 0;



    struct timespec ts;

    clock_gettime(CLOCK_MONOTONIC, &ts);

    uint64_t nowNs = (uint64_t)ts.tv_sec * 1000000000ULL + (uint64_t)ts.tv_nsec;



    if (s_lastFrameNs == 0) {

        s_lastFrameNs = nowNs;

        s_lastReportNs = nowNs;

        return;

    }



    float deltaMs = (float)(nowNs - s_lastFrameNs) / 1000000.0f;

    s_lastFrameNs = nowNs;



    if (s_sampleCount < MAX_SAMPLES) {

        s_frameTimes[s_sampleCount++] = deltaMs;

    }



    if (nowNs - s_lastReportNs >= 5000000000ULL) {

        if (s_sampleCount > 0) {

            float totalMs = 0.0f;

            float maxMs = 0.0f;

            for (int i = 0; i < s_sampleCount; ++i) {

                totalMs += s_frameTimes[i];

                if (s_frameTimes[i] > maxMs) maxMs = s_frameTimes[i];

            }

            float avgMs = totalMs / (float)s_sampleCount;

            float avgFps = (avgMs > 0.001f) ? (1000.0f / avgMs) : 0.0f;



            std::sort(s_frameTimes, s_frameTimes + s_sampleCount);

            int p99Idx = (int)((float)s_sampleCount * 0.99f);

            if (p99Idx >= s_sampleCount) p99Idx = s_sampleCount - 1;

            float worst1PctMs = s_frameTimes[p99Idx];



            __android_log_print(ANDROID_LOG_INFO, "PERF",

                "[PERF] Avg FPS: %.1f | Avg Frame: %.2f ms | 99th%% (worst 1%%): %.2f ms | Max: %.2f ms | Frames: %d",

                avgFps, avgMs, worst1PctMs, maxMs, s_sampleCount);

        }

        s_sampleCount = 0;

        s_lastReportNs = nowNs;

    }

}



void Render2dStuff()

{

    static bool s_firstFrameLogged = false;

    if (!s_firstFrameLogged) {

        s_firstFrameLogged = true;

        Diag_Breadcrumb("First frame rendered (Render2dStuff)");

    }

    ShowHud();





    if( CHook::CallFunction<bool>(g_libGTASA + (VER_x32 ? 0x001BB7F4 + 1 : 0x24EA90)) ) // emu_IsAltRenderTarget()

        CHook::CallFunction<void>(g_libGTASA + (VER_x32 ? 0x001BC20C + 1 : 0x24F5B8)); // emu_FlushAltRenderTarget()



    RwRenderStateSet(rwRENDERSTATEZTESTENABLE, RWRSTATE(FALSE));

    RwRenderStateSet(rwRENDERSTATEZWRITEENABLE, RWRSTATE(FALSE));

    RwRenderStateSet(rwRENDERSTATEVERTEXALPHAENABLE, RWRSTATE(TRUE));

    RwRenderStateSet(rwRENDERSTATESRCBLEND, RWRSTATE(rwBLENDSRCALPHA));

    RwRenderStateSet(rwRENDERSTATEDESTBLEND, RWRSTATE(rwBLENDINVSRCALPHA));

    RwRenderStateSet(rwRENDERSTATEFOGENABLE, RWRSTATE(rwRENDERSTATENARENDERSTATE));

    RwRenderStateSet(rwRENDERSTATECULLMODE, RWRSTATE(rwCULLMODECULLNONE));



#if VER_x32

    ( ( void(*)() )(g_libGTASA + 0x00437200 + 1) )(); // прицел

#else

    ( ( void(*)() )(g_libGTASA + 0x0051C694) )(); // прицелCHud::DrawCrossHairs(void)	000000000051C694

#endif



    CheckWannaOpenMap();



    auto radar = CTouchInterface::m_pWidgets[WIDGET_RADAR];

    // v1.27: input identico a base que anda -- sem reposicionar widget nenhum (radar incluso).
    if (false && radar) {

        radar->m_bEnabled = true;

        radar->m_Color = CRGBA(255, 255, 255, 255);



        float centerX = 50.0f;

        float centerY = 70.0f;

        float radiusX = 45.0f;

        float radiusY = 45.0f;



        if (!IsClassicHudMode()) {

            float virtWidth = (RsGlobal && RsGlobal->maximumHeight > 0)
                ? (448.0f * (float)RsGlobal->maximumWidth / (float)RsGlobal->maximumHeight)
                : 800.0f;

            // B7: margem direita de 45 unid. virtuais (antes o circulo
            // encostava a 45 da borda, mas em tela com notch/cutout ou
            // cantos arredondados a borda util e menor e o radar cortava).
            // Com cutout ligado no ini, afasta mais 25 unid. da borda.
            float safeRight = (pSettings && pSettings->Get().iCutout) ? 70.0f : 45.0f;
            radiusX = 40.0f;
            radiusY = 40.0f;
            centerX = virtWidth - safeRight - radiusX;
            centerY = 35.0f + radiusY;

        }



        if (pSettings && pSettings->Get().fHudRadarX > 0.0f) {

            centerX = pSettings->Get().fHudRadarX;

            centerY = pSettings->Get().fHudRadarY;

            radiusX = pSettings->Get().fHudRadarScale;

            radiusY = (pSettings->Get().fHudRadarScaleY > 0.0f) ? pSettings->Get().fHudRadarScaleY : radiusX;

        }



        // B7: nunca deixar o circulo sair da tela virtual (448 de altura).
        {
            float virtW = (RsGlobal && RsGlobal->maximumHeight > 0)
                ? (448.0f * (float)RsGlobal->maximumWidth / (float)RsGlobal->maximumHeight)
                : 800.0f;
            // v1.16: margem anti-corte de verdade. A posicao/raio que
            // vem do layout Java (Hud.updateRadarToCircleFrame) atropelava
            // a margem padrao e o circulo cortava na borda direita
            // (notch/cantos arredondados/pillarbox). Raio limitado e
            // centro sempre a pelo menos 26 unid. da borda util.
            if (radiusX > 44.0f) radiusX = 44.0f;
            if (radiusY > 44.0f) radiusY = 44.0f;
            const float margem = 26.0f;
            if (centerX - radiusX < margem) centerX = radiusX + margem;
            if (centerX + radiusX > virtW - margem) centerX = virtW - margem - radiusX;
            if (centerY - radiusY < 12.0f) centerY = radiusY + 12.0f;
            if (centerY + radiusY > 436.0f) centerY = 436.0f - radiusY;
        }

        radar->m_fOriginX = centerX;

        radar->m_fOriginY = centerY;

        radar->m_fScaleX  = radiusX;

        radar->m_fScaleY  = radiusY;



        if (RsGlobal && RsGlobal->maximumHeight > 0) {

            float mult = (float)RsGlobal->maximumHeight / 448.0f;

            radar->m_RectScreen.left   = (centerX - radiusX) * mult;

            radar->m_RectScreen.right  = (centerX + radiusX) * mult;

            radar->m_RectScreen.top    = (centerY - radiusY) * mult;

            radar->m_RectScreen.bottom = (centerY + radiusY) * mult;

        }

    }



    // Nexus v1.14 — botoes de acao grandes e legiveis (referencia de
    // ergonomia do video do Isaque em 2026-12-11, sem copiar arte):
    // mirar (alvo) em cima a direita, atirar (bala) no meio, correr
    // (boneco) grande no canto inferior, camera pequena na borda.
    // Os pictogramas sao os do proprio GTA; aqui so reposicionamos,
    // aumentamos (raio em unidades de 448 de altura: diametro de
    // 80-88 = ~18-20% da altura da tela, tamanho de dedo de verdade),
    // ampliamos a area de toque (retangulo acolchoado 30% maior que o
    // desenho) e tingimos nas cores do Nexus com alfa cheio para nao
    // sumir em fundo claro. Mesmo padrao por frame do radar acima.
    // Nao mexe em CONFIG/CELULAR/NEXUS (fileira superior esquerda do
    // renderKeys) nem no radar. O tamanho do botao de atirar respeita
    // o ajuste do editor de HUD (fButtonAttackSize, antes lido e
    // nunca aplicado) e a posicao personalizada do editor, se houver.
    // v1.27: bloco Nexus de botoes DESLIGADO. Ele escrevia origem/escala/retangulo
    // de toque todo frame (PED_MOVE escala 0.1, regioes invisiveis, estacionar fora
    // da tela) e o boneco nao andava. GTA volta a ser dono total dos widgets,
    // igual ao launcher dos outros. Visual dos botoes volta ao padrao do GTA.
    if (false && CTouchInterface::m_pWidgets && RsGlobal && RsGlobal->maximumHeight > 0) {

        float virtW = 448.0f * (float)RsGlobal->maximumWidth / (float)RsGlobal->maximumHeight;

        float mult = (float)RsGlobal->maximumHeight / 448.0f;

        // v1.21: tamanho/transparencia dos botoes (configuracoes do
        // launcher, via settings.ini). Padrao 1.0/1.0 = arco v1.20
        // intacto. O centro nao muda; so o raio (desenho + toque) e o
        // alfa. Em 130% os botoes vizinhos podem encostar: escolha do
        // jogador, e as travas de borda abaixo continuam valendo.
        float nexusBtnScale = 1.0f;
        float nexusBtnOpacity = 1.0f;
        if (pSettings) {
            nexusBtnScale = pSettings->Get().fButtonScale;
            nexusBtnOpacity = pSettings->Get().fButtonOpacity;
        }
        if (nexusBtnScale < 0.70f) nexusBtnScale = 0.70f;
        if (nexusBtnScale > 1.30f) nexusBtnScale = 1.30f;
        if (nexusBtnOpacity < 0.30f) nexusBtnOpacity = 0.30f;
        if (nexusBtnOpacity > 1.0f) nexusBtnOpacity = 1.0f;

        auto nexusBotao = [&](int id, float xFrac, float y448, float raio, CRGBA cor) {

            auto w = CTouchInterface::m_pWidgets[id];

            if (!w) return;

            raio *= nexusBtnScale;
            cor.a = (uint8_t)((float)cor.a * nexusBtnOpacity);

            float cx = xFrac * virtW;

            float cy = y448;

            // Nunca deixar o botao sair da tela virtual. v1.16: margem
            // de 18 unid. (antes 2) -- o pictograma desenha um pouco
            // alem do raio e o correr cortava no rodape/borda.
            if (cx - raio < 18.0f) cx = raio + 18.0f;
            if (cx + raio > virtW - 18.0f) cx = virtW - 18.0f - raio;
            if (cy - raio < 18.0f) cy = raio + 18.0f;
            if (cy + raio > 430.0f) cy = 430.0f - raio;

            w->m_fOriginX = cx;
            w->m_fOriginY = cy;
            w->m_fScaleX = raio;
            w->m_fScaleY = raio;
            w->m_Color = cor;

            w->m_RectScreen.left   = (cx - raio) * mult;
            w->m_RectScreen.right  = (cx + raio) * mult;
            w->m_RectScreen.top    = (cy - raio) * mult;
            w->m_RectScreen.bottom = (cy + raio) * mult;

            float toque = raio * 1.30f;
            w->m_RectPaddedScreen.left   = (cx - toque) * mult;
            w->m_RectPaddedScreen.right  = (cx + toque) * mult;
            w->m_RectPaddedScreen.top    = (cy - toque) * mult;
            w->m_RectPaddedScreen.bottom = (cy + toque) * mult;

        };

        // v1.16: com dialogo (login/menus), teclado ou chat aberto, os
        // botoes de gameplay somem (estacionados fora da tela; a posicao
        // normal volta sozinha no frame seguinte ao fechar, porque este
        // bloco reposiciona tudo a cada frame). Antes punho/mira/camera
        // ficavam ao redor do dialogo de login.
        const bool esconderBotoes =
            (pUI && ((pUI->dialog() && pUI->dialog()->visible()) ||
                     (pUI->keyboard() && pUI->keyboard()->visible()) ||
                     (pUI->chat() && pUI->chat()->isKeyboardActive())));
        auto nexusEsconder = [&](int id) {
            auto w = CTouchInterface::m_pWidgets[id];
            if (!w) return;
            w->m_fOriginX = -600.0f;
            w->m_fOriginY = -600.0f;
            w->m_RectScreen.left = -900.0f;
            w->m_RectScreen.right = -800.0f;
            w->m_RectScreen.top = -900.0f;
            w->m_RectScreen.bottom = -800.0f;
            w->m_RectPaddedScreen = w->m_RectScreen;
        };
        // v1.20: regiao de TOQUE invisivel de verdade. No video o
        // PED_MOVE desenhava a caixa preta quadrada mesmo com alpha 0
        // (o GTA ignora o alpha da regiao) e o WIDGET_SPRINT desenhava
        // o boneco de correr deslocado p/ baixo, cortado no rodape,
        // deixando o circulo do BUTTON_SPRINT vazio. Correcao: escala
        // de desenho ~0 (nada desenhado) mantendo o retangulo de toque
        // inteiro -- o toque continua onde o dedo espera.
        auto nexusRegiaoInvisivel = [&](int id, float xFrac, float y448, float rx, float ry) {
            auto w = CTouchInterface::m_pWidgets[id];
            if (!w) return;
            float cx = xFrac * virtW;
            float cy = y448;
            if (cx - rx < 10.0f) cx = rx + 10.0f;
            if (cx + rx > virtW - 10.0f) cx = virtW - 10.0f - rx;
            if (cy + ry > 438.0f) cy = 438.0f - ry;
            w->m_fOriginX = cx;
            w->m_fOriginY = cy;
            // v1.26 botoes3: geometria EXATA da v1.22, que andava
            // (escala de desenho 0.1 + RectScreen CHEIO). Historico:
            // v1.23 encolheu o RectScreen p/ 4px e matou o toque;
            // v1.25 voltou o RectScreen cheio mas trocou a escala
            // p/ rx/ry -- e o boneco continuou sem andar no video
            // de 16/12 (bolinha mexe, camera gira, zero deslocamento;
            // nao da p/ provar que o APK instalado era mesmo a
            // v1.25). A escala entra na conta de deflexao do
            // PED_MOVE no GTA: com rx/ry o vetor pode sair zerado/
            // fora da faixa e o ped nao anda. Volta o que andava.
            w->m_fScaleX = 0.1f;
            w->m_fScaleY = 0.1f;
            w->m_Color = CRGBA(255, 255, 255, 0);
            w->m_RectScreen.left   = (cx - rx) * mult;
            w->m_RectScreen.right  = (cx + rx) * mult;
            w->m_RectScreen.top    = (cy - ry) * mult;
            w->m_RectScreen.bottom = (cy + ry) * mult;
            w->m_RectPaddedScreen = w->m_RectScreen;
        };
        // Regiao eliptica (joystick): mesmo padrao, raios X/Y separados.
        auto nexusRegiao = [&](int id, float xFrac, float y448, float rx, float ry) {
            auto w = CTouchInterface::m_pWidgets[id];
            if (!w) return;
            float cx = xFrac * virtW;
            float cy = y448;
            if (cx - rx < 10.0f) cx = rx + 10.0f;
            if (cy + ry > 438.0f) cy = 438.0f - ry;
            w->m_fOriginX = cx;
            w->m_fOriginY = cy;
            w->m_fScaleX = rx;
            w->m_fScaleY = ry;
            w->m_RectScreen.left   = (cx - rx) * mult;
            w->m_RectScreen.right  = (cx + rx) * mult;
            w->m_RectScreen.top    = (cy - ry) * mult;
            w->m_RectScreen.bottom = (cy + ry) * mult;
            w->m_RectPaddedScreen = w->m_RectScreen;
        };

        // v1.19 (teste 2026-12-13, "impossivel jogar"): no video os
        // pedais de veiculo (acelerar ciano, freio roxo, freio de mao
        // pneu) eram desenhados A PE por cima de correr/atirar, o
        // boneco de correr cortava no rodape, a mira cobria o dinheiro
        // e o joystick era uma caixa preta gigante. Causas: (1) ninguem
        // escondia os widgets do modo errado -- o hook de SetEnabled
        // so age quando o GTA chama, e o desenho continua se o widget
        // ja estava ligado; (2) cores opacas alpha 255; (3) mira no
        // mesmo canto do radar/dinheiro/TAB do HUD Java.
        // Correcao: a cada frame, widget do modo errado e ESTACIONADO
        // fora da tela (mesmo mecanismo do dialogo; nao mexe no
        // m_bEnabled, entao ao trocar de modo a posicao volta sozinha
        // no frame seguinte e o GTA continua dono de ligar/desligar).
        // Icones brancos translucidos como no launcher de referencia
        // (ergonomia, sem copiar arte/codigo de terceiros).
        const CRGBA icone(255, 255, 255, 185);
        const CRGBA iconeForte(255, 255, 255, 220);
        const CRGBA iconeFraco(255, 255, 255, 140);

        CPlayerPed* pPedLocal = pGame ? pGame->FindPlayerPed() : nullptr;
        const bool emVeiculo = pPedLocal && pPedLocal->IsInVehicle();

        // v1.23 auditoria: arco ancorado na borda DIREITA (offset em
        // unidades virtuais), joystick/direcao na ESQUERDA. Antes era
        // fracao da largura: em 20:9 o correr ficava a ~47 unid. do
        // canto (longe do polegar) e em 4:3 atirar/entrar-no-carro e
        // trocar-arma/mirar tinham areas de toque sobrepostas.
        auto dirX = [&](float offset) { return (virtW - offset) / virtW; };
        auto esqX = [&](float offset) { return offset / virtW; };
        // Mirar: abaixo do cluster radar/dinheiro/TAB (que ocupa o
        // topo-direita ate ~y162), a esquerda da camera.
        nexusBotao(WidgetIDs::WIDGET_ENTER_TARGETING, 0.845f, 212.0f, 32.0f, icone);
        nexusBotao(WidgetIDs::WIDGET_EXIT_TARGETING,  0.845f, 212.0f, 32.0f, icone);

        // Trocar de arma: a esquerda do mirar, mesmo tamanho de dedo
        // (antes estacionado fora da tela; tocar na arma do HUD Java
        // continua valendo tambem).
        nexusBotao(WidgetIDs::WIDGET_SWAP_WEAPONS, 0.750f, 212.0f, 26.0f, icone);

        // Atirar: meio-direita do arco. Posicao/tamanho do editor de
        // HUD valem quando o jogador personalizou (x em 1920, y 1080).
        {
            float xFrac = 0.835f;
            float y448 = 292.0f;
            float raio = 38.0f;
            bool aplicar = true;
            if (pSettings) {
                float tam = pSettings->Get().fButtonAttackSize;
                if (tam > 0.0f) {
                    float fator = tam / 100.0f;
                    if (fator < 0.6f) fator = 0.6f;
                    if (fator > 1.8f) fator = 1.8f;
                    raio = 38.0f * fator;
                }
                float ex = pSettings->Get().fButtonAttackX;
                float ey = pSettings->Get().fButtonAttackY;
                if (ex > 0.0f && ey > 0.0f) {
                    xFrac = ex / 1920.0f;
                    y448 = (ey / 1080.0f) * 448.0f;
                    if (xFrac < 0.5f) xFrac = 0.5f;
                    if (xFrac > 0.97f) xFrac = 0.97f;
                }
                if (pSettings->Get().iButtonAttackNew == 0) aplicar = false;
            }
            if (aplicar)
                nexusBotao(WidgetIDs::WIDGET_ATTACK, xFrac, y448, raio, iconeForte);
        }

        // Correr/nadar: canto inferior direito, INTEIRO na tela com
        // folga (368+38=406 de 448; no video o boneco cortava no
        // rodape e o circulo ficava vazio -- era a regiao SPRINT
        // desenhando deslocada, agora invisivel com toque mantido).
        // v1.24: 368->372: a area de toque do correr encostava na do
        // atirar (dist. 98,7 < soma dos toques 98,8).
        // v1.26 botoes3: correr/nadar no centro ORIGINAL da v1.22
        // (0.915 da largura, y368), icone e regiao de toque juntos.
        nexusBotao(WidgetIDs::WIDGET_BUTTON_SPRINT, 0.915f, 368.0f, 38.0f, iconeForte);
        nexusRegiaoInvisivel(WidgetIDs::WIDGET_SPRINT, 0.915f, 368.0f, 49.0f, 49.0f);
        nexusBotao(WidgetIDs::WIDGET_BUTTON_SWIM, 0.915f, 368.0f, 38.0f, iconeForte);
        // Agachar: a esquerda do correr, sem embolar com atirar.
        // v1.20: o icone de MERGULHAR (DIVE) aparecia em terra firme
        // por cima do agachar (video na praca) -- o GTA liga esse
        // widget fora da agua e nao ha sinal confiavel de "na agua"
        // no cliente. Estacionado sempre: em terra some, e na agua
        // quem nada e o botao de nadar no lugar do correr.
        nexusBotao(WidgetIDs::WIDGET_BUTTON_CROUCH, 0.750f, 378.0f, 28.0f, icone);
        nexusEsconder(WidgetIDs::WIDGET_BUTTON_DIVE);

        // Camera e entrar/sair: coluna da borda direita, abaixo do TAB.
        // v1.24: camera/entrar colados na borda (44->40/42): mais
        // folga de toque entre camera e mirar.
        nexusBotao(WidgetIDs::WIDGET_CAM_TOGGLE, 0.945f, 212.0f, 22.0f, iconeFraco);
        nexusBotao(WidgetIDs::WIDGET_ENTER_CAR, 0.945f, 275.0f, 24.0f, icone);

        // Veiculo: mesmo arco (acelerar onde corre, freio onde
        // agacha, mao onde atira, buzina onde mira, direcao no
        // lugar do joystick).
        nexusBotao(WidgetIDs::WIDGET_ACCELERATE, 0.915f, 368.0f, 38.0f, iconeForte);
        nexusBotao(WidgetIDs::WIDGET_BRAKE, 0.750f, 378.0f, 32.0f, icone);
        nexusBotao(WidgetIDs::WIDGET_VEHICLE_STEER_LEFT, 0.070f, 368.0f, 34.0f, icone);
        nexusBotao(WidgetIDs::WIDGET_VEHICLE_STEER_RIGHT, 0.190f, 368.0f, 34.0f, icone);
        nexusBotao(WidgetIDs::WIDGET_HORN, 0.845f, 212.0f, 28.0f, iconeFraco);
        nexusBotao(WidgetIDs::WIDGET_HANDBRAKE, 0.835f, 292.0f, 34.0f, icone);
        nexusBotao(WidgetIDs::WIDGET_CAR_SHOOT, 0.835f, 292.0f, 34.0f, icone);

        // Joystick limpo: regiao de toque invisivel de verdade
        // (escala de desenho ~0, retangulo de toque inteiro -- o
        // alpha 0 sozinho nao escondia a caixa preta) e so o circulo
        // do polegar desenhado, como na referencia.
        // v1.26 botoes3: joystick no centro ORIGINAL da v1.22
        // (0.115 da largura, y358), regiao e circulo juntos.
        nexusRegiaoInvisivel(WidgetIDs::WIDGET_PED_MOVE, 0.115f, 358.0f, 72.0f, 62.0f);
        nexusBotao(WidgetIDs::WIDGET_THUMB_CIRCLE, 0.115f, 358.0f, 46.0f, iconeFraco);

        // Widgets sem uso no Nexus (telefone e o CELULAR da fileira):
        // estacionados sempre, para nao desenharem icone solto.
        // (SWAP_WEAPONS agora tem lugar no arco, acima.)
        nexusEsconder(WidgetIDs::WIDGET_PHONE);
        nexusEsconder(WidgetIDs::WIDGET_VC_SHOOT);
        nexusEsconder(WidgetIDs::WIDGET_VC_SHOOT_ALT);

        if (!emVeiculo) {
            // A PE: nenhum pedal/buzina/direcao desenhado nem tocavel.
            nexusEsconder(WidgetIDs::WIDGET_ACCELERATE);
            nexusEsconder(WidgetIDs::WIDGET_BRAKE);
            nexusEsconder(WidgetIDs::WIDGET_HANDBRAKE);
            nexusEsconder(WidgetIDs::WIDGET_HORN);
            nexusEsconder(WidgetIDs::WIDGET_CAR_SHOOT);
            nexusEsconder(WidgetIDs::WIDGET_VEHICLE_STEER_LEFT);
            nexusEsconder(WidgetIDs::WIDGET_VEHICLE_STEER_RIGHT);
            nexusEsconder(WidgetIDs::WIDGET_VEHICLE_SHOOT_LEFT);
            nexusEsconder(WidgetIDs::WIDGET_VEHICLE_SHOOT_RIGHT);
            nexusEsconder(WidgetIDs::WIDGET_NITRO);
            nexusEsconder(WidgetIDs::WIDGET_HYDRAULICS);
        } else {
            // NO VEICULO: nenhum botao a pe desenhado nem tocavel.
            nexusEsconder(WidgetIDs::WIDGET_ENTER_TARGETING);
            nexusEsconder(WidgetIDs::WIDGET_EXIT_TARGETING);
            nexusEsconder(WidgetIDs::WIDGET_ATTACK);
            nexusEsconder(WidgetIDs::WIDGET_BUTTON_SPRINT);
            nexusEsconder(WidgetIDs::WIDGET_SPRINT);
            nexusEsconder(WidgetIDs::WIDGET_BUTTON_SWIM);
            nexusEsconder(WidgetIDs::WIDGET_BUTTON_DIVE);
            nexusEsconder(WidgetIDs::WIDGET_BUTTON_CROUCH);
            nexusEsconder(WidgetIDs::WIDGET_SWAP_WEAPONS);
            nexusEsconder(WidgetIDs::WIDGET_PED_MOVE);
            nexusEsconder(WidgetIDs::WIDGET_THUMB_CIRCLE);
        }

        if (esconderBotoes) {
            nexusEsconder(WidgetIDs::WIDGET_ENTER_TARGETING);
            nexusEsconder(WidgetIDs::WIDGET_EXIT_TARGETING);
            nexusEsconder(WidgetIDs::WIDGET_ATTACK);
            nexusEsconder(WidgetIDs::WIDGET_BUTTON_SPRINT);
            nexusEsconder(WidgetIDs::WIDGET_SPRINT);
            nexusEsconder(WidgetIDs::WIDGET_BUTTON_SWIM);
            nexusEsconder(WidgetIDs::WIDGET_BUTTON_DIVE);
            nexusEsconder(WidgetIDs::WIDGET_BUTTON_CROUCH);
            nexusEsconder(WidgetIDs::WIDGET_SWAP_WEAPONS);
            nexusEsconder(WidgetIDs::WIDGET_CAM_TOGGLE);
            nexusEsconder(WidgetIDs::WIDGET_PED_MOVE);
            nexusEsconder(WidgetIDs::WIDGET_THUMB_CIRCLE);
            nexusEsconder(WidgetIDs::WIDGET_ENTER_CAR);
            nexusEsconder(WidgetIDs::WIDGET_ACCELERATE);
            nexusEsconder(WidgetIDs::WIDGET_BRAKE);
            nexusEsconder(WidgetIDs::WIDGET_VEHICLE_STEER_LEFT);
            nexusEsconder(WidgetIDs::WIDGET_VEHICLE_STEER_RIGHT);
            nexusEsconder(WidgetIDs::WIDGET_HORN);
            nexusEsconder(WidgetIDs::WIDGET_HANDBRAKE);
            nexusEsconder(WidgetIDs::WIDGET_CAR_SHOOT);
        }

    }



    // v1.26 botoes3: diag de INPUT 1x/s no diag_log.txt (infra
    // Diag_Breadcrumb existente). Discrimina no proximo teste:
    // wKeyLR/wKeyUD zerados com o dedo no joystick = toque nao vira
    // tecla; teclas vivas e boneco parado = PlayerInFocus/curPlayer
    // ou input do jogo desligado (modal preso). Linha curta de
    // proposito: o buffer do Diag_Breadcrumb tem 256 bytes.
    {
        static uint64_t s_ultimoDiagInputNs = 0;
        struct timespec tsDiag;
        clock_gettime(CLOCK_MONOTONIC, &tsDiag);
        uint64_t agoraDiagNs = (uint64_t)tsDiag.tv_sec * 1000000000ULL + (uint64_t)tsDiag.tv_nsec;
        if (false && agoraDiagNs - s_ultimoDiagInputNs >= 1000000000ULL) { // v1.27 sem fsync 1x/s
            s_ultimoDiagInputNs = agoraDiagNs;
            auto pedMove = (CTouchInterface::m_pWidgets)
                ? CTouchInterface::m_pWidgets[WidgetIDs::WIDGET_PED_MOVE] : nullptr;
            char bufDiag[224];
            snprintf(bufDiag, sizeof(bufDiag),
                "INPUT lr=%d ud=%d focus=%d cur=%d gameInput=%d dlgJava=%d pedMove en=%d org=%.0f,%.0f scale=%.2f,%.2f rect=%.0f,%.0f,%.0f,%.0f",
                (int)(int16_t)LocalPlayerKeys.wKeyLR,
                (int)(int16_t)LocalPlayerKeys.wKeyUD,
                (int)CWorld::PlayerInFocus,
                (int)byteCurPlayer,
                pGame ? (pGame->IsGameInputEnabled() ? 1 : 0) : -1,
                g_bNexusJavaDialogVisible ? 1 : 0,
                pedMove ? (pedMove->m_bEnabled ? 1 : 0) : -1,
                pedMove ? pedMove->m_fOriginX : -1.0f,
                pedMove ? pedMove->m_fOriginY : -1.0f,
                pedMove ? pedMove->m_fScaleX : -1.0f,
                pedMove ? pedMove->m_fScaleY : -1.0f,
                pedMove ? pedMove->m_RectScreen.left : -1.0f,
                pedMove ? pedMove->m_RectScreen.top : -1.0f,
                pedMove ? pedMove->m_RectScreen.right : -1.0f,
                pedMove ? pedMove->m_RectScreen.bottom : -1.0f);
            Diag_Breadcrumb(bufDiag);
        }
    }



    // Reset CEntryExitManager::ms_exitEnterState so CHud::DrawRadar and CRadar::DrawMap never get skipped

    *(uint32_t*)(g_libGTASA + (VER_x32 ? 0x7a1eac : 0x982090)) = 0;



#if VER_x32

    ((void (*)())(g_libGTASA + 0x00437B0C + 1))(); // DrawRadar

#else

    ((void (*)())(g_libGTASA + 0x51CFF0))();

#endif



    ((void(*)(bool))(g_libGTASA + (VER_x32 ? 0x002B0BD8 + 1 : 0x36FB00)))(false);

    CHook::CallFunction<void>("_Z12emu_GammaSeth", 1);

    ((void (*)(bool))(g_libGTASA + (VER_x32 ? 0x0054BDD4 + 1 : 0x66B678)))(1u); // CMessages::Display

    ((void (*)(bool))(g_libGTASA + (VER_x32 ? 0x005A9120 + 1 : 0x6CCEA0)))(1u); // CFont::RenderFontBuffer

    CHook::CallFunction<void>("_Z12emu_GammaSeth", 0);



    if (pNetGame) {

        CTextDrawPool* pTextDrawPool = pNetGame->GetTextDrawPool();

        if (pTextDrawPool) pTextDrawPool->Draw();

    }



    if (pUI) pUI->render();

    UpdatePerfTracking();

}





/* =============================================================================== */

#include "game/CGPS.hpp"

extern GPS* pGPS;



int (*CRadar__SetCoordBlip)(int r0, float X, float Y, float Z, int r4, int r5, char *name);

int CRadar__SetCoordBlip_hook(int r0, float X, float Y, float Z, int r4, int r5, char *name)

{

    if (pNetGame && !strncmp(name, "CODEWAY", 7))

    {

        float findZ = CWorld::FindGroundZForCoord(X, Y) + 1.5f;

        CVector pos = { X, Y, findZ - 1.5f };





        GPS::Set(pos, true);

        RakNet::BitStream bsSend;

        bsSend.Write(X);

        bsSend.Write(Y);

        bsSend.Write(findZ);

        pNetGame->GetRakClient()->RPC(&RPC_MapMarker, &bsSend, HIGH_PRIORITY, RELIABLE, 0, false, UNASSIGNED_NETWORK_ID, nullptr);

    }



    return CRadar__SetCoordBlip(r0, X, Y, Z, r4, r5, name);

}







/* =============================================================================== */



void(*CRadar_DrawRadarGangOverlay)(uint32_t unk);

void CRadar_DrawRadarGangOverlay_hook(uint32_t unk)

{

    if (pNetGame)

    {

        CGangZonePool *pGangZonePool = pNetGame->GetGangZonePool();

        if (pGangZonePool) {

            pGangZonePool->Draw(unk);

        }

    }

}



/* =============================================================================== */



typedef struct {

    CVector     vecPosObject;

    CQuaternion m_qRotation;

    int32       wModelIndex;

    union {

        struct { // CFileObjectInstanceType

            uint32 m_nAreaCode : 8;

            uint32 m_bRedundantStream : 1;

            uint32 m_bDontStream : 1; // Merely assumed, no countercheck possible.

            uint32 m_bUnderwater : 1;

            uint32 m_bTunnel : 1;

            uint32 m_bTunnelTransition : 1;

            uint32 m_nReserved : 19;

        };

        uint32 m_nInstanceType;

    };

    int32 m_nLodInstanceIndex; // -1 - without LOD model

} stLoadObjectInstance;

VALIDATE_SIZE(stLoadObjectInstance, (VER_x32 ? 0x28 : 0x28));



extern int iBuildingToRemoveCount;

extern std::list<REMOVE_BUILDING_DATA> RemoveBuildingData;

void (*CEntity_Render)(CEntityGTA* pEntity);

int g_iLastRenderedObject;



void CEntity_Render_hook(CEntityGTA* pEntity)

{

    if (!pEntity) return;



#if defined(ENABLE_RENDER_DIAGNOSTICS) || defined(DIAG_BUILD)

    g_RenderBreadcrumb.entityPtr = (uintptr_t)pEntity;

    g_RenderBreadcrumb.modelIndex = pEntity->m_nModelIndex;

    g_RenderBreadcrumb.entityType = (uint32_t)pEntity->GetType();

    g_RenderBreadcrumb.entityRenderCount++;

#endif



    if (iBuildingToRemoveCount > 0)

    {

        eEntityType entityType = pEntity->GetType();

        if (entityType == ENTITY_TYPE_BUILDING || entityType == ENTITY_TYPE_DUMMY)

        {

            uint16_t modelId = pEntity->m_nModelIndex;

            const CVector& pos = pEntity->GetPosition();



            for (const auto &entry : RemoveBuildingData)

            {

                if (entry.usModelIndex == (uint16_t)-1 || entry.usModelIndex == modelId)

                {

                    float fDistance = GetDistance(entry.vecPos, pos);

                    if (fDistance <= entry.fRange)

                    {

                        HideEntity(pEntity);

                        return;

                    }

                }

            }

        }

    }



    g_iLastRenderedObject = pEntity->GetModelId();



    CEntity_Render(pEntity);

}

void (*CObject_Render)(CObjectGta* thiz);

void CObject_Render_hook(CObjectGta* thiz)

{

    if (!thiz) return;



#if defined(ENABLE_RENDER_DIAGNOSTICS) || defined(DIAG_BUILD)

    g_RenderBreadcrumb.entityPtr = (uintptr_t)thiz;

    g_RenderBreadcrumb.modelIndex = thiz->m_nModelIndex;

    g_RenderBreadcrumb.entityType = (uint32_t)thiz->GetType();

    g_RenderBreadcrumb.entityRenderCount++;

#endif



    if (pNetGame && pNetGame->GetObjectPool())

    {

        CObject *pObject = pNetGame->GetObjectPool()->FindObjectFromGtaPtr(thiz);

        if (pObject && pObject->m_pEntity)

        {

            RwObject* rwObject = (RwObject*)pObject->m_pEntity->m_pRwObject;

            if (rwObject && rwObject->parent)

            {

                // SetObjectMaterial

                if (pObject->m_bHasMaterial || pObject->m_bHasMaterialText)

                {

                    RwFrameForAllObjects((RwFrame*)rwObject->parent, (RwObject *(*)(RwObject *, void *))ObjectMaterialCallBack, pObject);

                }

                // SetObjectMaterialText

                if (pObject->m_bHasMaterialText)

                {

                    RwFrameForAllObjects((RwFrame*)rwObject->parent, (RwObject *(*)(RwObject *, void *))ObjectMaterialTextCallBack, pObject);

                }

            }

        }

    }



    CObject_Render(thiz);

}



void (*CTaskComplexLeaveCar)(uintptr_t** thiz, CVehicleGTA* pVehicle, int iTargetDoor, int iDelayTime, bool bSensibleLeaveCar, bool bForceGetOut);

void CTaskComplexLeaveCar_hook(uintptr_t** thiz, CVehicleGTA* pVehicle, int iTargetDoor, int iDelayTime, bool bSensibleLeaveCar, bool bForceGetOut)

{

    uintptr_t dwRetAddr = 0;

    __asm__ volatile ("mov %0, lr" : "=r" (dwRetAddr));

    dwRetAddr -= g_libGTASA;



    if (dwRetAddr == 0x409A42+1 || dwRetAddr == 0x40A818+1)

    {

        if (pNetGame)

        {

            if ((CVehicleGTA*)GamePool_FindPlayerPed()->pVehicle == pVehicle)

            {

                CVehiclePool* pVehiclePool = pNetGame->GetVehiclePool();

                VEHICLEID VehicleID = pVehiclePool->FindIDFromGtaPtr((CVehicleGTA*)GamePool_FindPlayerPed()->pVehicle);

                if (VehicleID != INVALID_VEHICLE_ID)

                {

                    CVehicle* pVehicle = pVehiclePool->GetAt(VehicleID);

                    CLocalPlayer* pLocalPlayer = pNetGame->GetPlayerPool()->GetLocalPlayer();

                    if (pVehicle && pLocalPlayer)

                    {

                        if (pVehicle->IsATrainPart())

                        {

                            RwMatrix mat = pVehicle->m_pVehicle->GetMatrix().ToRwMatrix();

                            pLocalPlayer->GetPlayerPed()->RemoveFromVehicleAndPutAt(mat.pos.x + 2.5f, mat.pos.y + 2.5f, mat.pos.z);

                        }

                        else

                        {

                            pLocalPlayer->SendExitVehicleNotification(VehicleID);

                        }

                    }

                }

            }

        }

    }



    (*CTaskComplexLeaveCar)(thiz, pVehicle, iTargetDoor, iDelayTime, bSensibleLeaveCar, bForceGetOut);

}



/* =============================================================================== */



uint32_t CRadar__GetRadarTraceColor(uint32_t color, uint8_t bright, uint8_t friendly)

{

    return TranslateColorCodeToRGBA(color);

}



#if VER_x32

uint32_t CHudColours__GetIntColour(uint32 colour_id)

{

	return TranslateColorCodeToRGBA(colour_id);

}

#else

uint32_t CHudColours__GetIntColour(uintptr* thiz, uint8 colour_id)

{

    return TranslateColorCodeToRGBA(colour_id);

}

#endif



/* =============================================================================== */



void (*AND_TouchEvent)(int type, int num, int posX, int posY);

void AND_TouchEvent_hook(int type, int num, int posX, int posY)

{

    // Estado do toque no radar (declarado aqui p/ os bloqueios abaixo
    // poderem limpar: POP engolido por dialogo/textdraw nao pode
    // deixar o estado preso e abrir o mapa num POP futuro qualquer).
    static bool s_bRadarTouchDown = false;
    static int s_iRadarDownPointer = -1;
    static int s_iRadarDownX = 0;
    static int s_iRadarDownY = 0;
    if (type == 1 && s_bRadarTouchDown && s_iRadarDownPointer == num &&
        ((pUI && pUI->keyboard() && pUI->keyboard()->visible()) ||
         (pUI && pUI->dialog() && pUI->dialog()->visible()))) {
        s_bRadarTouchDown = false;
        s_iRadarDownPointer = -1;
    }

    // imgui

    if (pUI) {

        pUI->OnTouchEvent(type, num, posX, posY);

    }



    // v1.28 ciclo2: pGame pode ainda nao existir no primeiro toque;
    // dereferenciar sem guarda fechava o app. Sem jogo, toque cai.
    if (!pGame)
        return;

    if (pGame->IsGamePaused()) {

        // Ciclo seguinte: POP durante a pausa tambem limpa o estado
        // do radar, senao ele fica preso e um POP futuro perto do
        // radar abre o mapa sem toque no radar.
        if (type == 1 && s_bRadarTouchDown && s_iRadarDownPointer == num) {
            s_bRadarTouchDown = false;
            s_iRadarDownPointer = -1;
        }

        return AND_TouchEvent(type, num, posX, posY);

    }



    if (pUI != nullptr)

    {

        switch (type)

        {

            case 2: // push

                pUI->touchEvent(ImVec2(posX, posY), TouchType::push, num);

                break;



            case 3: // move

                pUI->touchEvent(ImVec2(posX, posY), TouchType::move, num);

                break;



            case 1: // pop

                pUI->touchEvent(ImVec2(posX, posY), TouchType::pop, num);

                break;

        }







        // v1.18: dialogo Java (login/menus) aberto bloqueia o jogo --
        // antes o toque vazava para o GTA atras do login (camera/
        // joystick/botoes respondiam com o dialogo na frente).
        // v1.26: gate nativo do dialogo Java removido -- dialogo real
        // bloqueia na camada Java (tela cheia clicavel); flag presa
        // invisivel matava todo toque para sempre.

        if ((pUI->keyboard() && pUI->keyboard()->visible()) ||
            (pUI->dialog() && pUI->dialog()->visible())) {

            AND_TouchEvent(1, num, posX, posY); // v1.28 pop do dedo certo NA POSICAO REAL (0,0 nao soltava o widget do joystick: boneco preso andando sozinho)

            return;

        }



        if (pUI->isKeysWindowHovered(ImVec2(posX, posY))) {

            // Ciclo seguinte: POP engolido aqui limpa o radar (igual
            // dialogo/teclado no topo), nao abre mapa depois.
            if (type == 1 && s_bRadarTouchDown && s_iRadarDownPointer == num) {
                s_bRadarTouchDown = false;
                s_iRadarDownPointer = -1;
            }

            AND_TouchEvent(1, num, posX, posY); // v1.28 pop do dedo certo NA POSICAO REAL (0,0 nao soltava o widget do joystick: boneco preso andando sozinho)

            return;

        }



        // v1.23: chat NAO consome o toque do GTA. Antes qualquer dedo
        // comecando sobre a caixa do chat (42% x 30% da tela) era
        // engolido: camera/joystick mortos naquela area. Tocar no
        // chat continua abrindo o teclado (UI::touchEvent, no pop
        // sem arrastar); arrastar gira a camera como na referencia.
        if (false) {

            AND_TouchEvent(1, num, posX, posY); // v1.28 pop do dedo certo NA POSICAO REAL (0,0 nao soltava o widget do joystick: boneco preso andando sozinho)

            return;

        }

        else

        {

            if (pNetGame && pNetGame->GetTextDrawPool())

            {

                if (!pNetGame->GetTextDrawPool()->onTouchEvent(type, num, posX, posY)) {

                    // Ciclo seguinte: POP engolido pelo textdraw
                    // limpa o radar, nao abre mapa depois.
                    if (type == 1 && s_bRadarTouchDown && s_iRadarDownPointer == num) {
                        s_bRadarTouchDown = false;
                        s_iRadarDownPointer = -1;
                    }

                    return AND_TouchEvent(1, num, posX, posY); // v1.28 pop do dedo certo NA POSICAO REAL (0,0 nao soltava o widget do joystick: boneco preso andando sozinho)

                }

            }

        }

    }



    // Check Radar tap to open map (estado declarado no topo da funcao)

    auto radarWidget = (CTouchInterface::m_pWidgets) ? CTouchInterface::m_pWidgets[WIDGET_RADAR] : nullptr;

    if (radarWidget && radarWidget->m_bEnabled)

    {

        float pad = 20.0f;

        bool bInside = (posX >= (radarWidget->m_RectScreen.left - pad) &&

                        posX <= (radarWidget->m_RectScreen.right + pad) &&

                        posY >= (radarWidget->m_RectScreen.top - pad) &&

                        posY <= (radarWidget->m_RectScreen.bottom + pad));



        if (type == 2) // TOUCH_PUSH

        {

            if (bInside) {

                s_bRadarTouchDown = true;

                s_iRadarDownPointer = num;

                s_iRadarDownX = posX;

                s_iRadarDownY = posY;

                AND_TouchEvent(1, num, posX, posY); // v1.28 pop do dedo certo NA POSICAO REAL (0,0 nao soltava o widget do joystick: boneco preso andando sozinho)

                return;

            }

        }

        else if (type == 1) // TOUCH_POP

        {

            if (s_bRadarTouchDown && (s_iRadarDownPointer == num || s_iRadarDownPointer == -1)) {

                s_bRadarTouchDown = false;

                s_iRadarDownPointer = -1;

                // v1.28 ciclo2: POP vindo de ACTION_CANCEL nao e
                // toque no radar -- nao abre o mapa.
                if (!g_touchCancelInProgress &&
                    abs(posX - s_iRadarDownX) < 80 && abs(posY - s_iRadarDownY) < 80) {


                    TriggerOpenMap();

                }

                AND_TouchEvent(1, num, posX, posY); // v1.28 pop do dedo certo NA POSICAO REAL (0,0 nao soltava o widget do joystick: boneco preso andando sozinho)

                return;

            }

        }

        else if (type == 3) // TOUCH_MOVE

        {

            if (s_bRadarTouchDown && s_iRadarDownPointer == num) {

                AND_TouchEvent(1, num, posX, posY); // v1.28 pop do dedo certo NA POSICAO REAL (0,0 nao soltava o widget do joystick: boneco preso andando sozinho)

                return;

            }

        }

    }



    // Ciclo seguinte: radar desligado/sumiu entre o DOWN e o POP
    // (troca de modo/dialogo): limpa o estado e deixa o POP seguir
    // o caminho normal abaixo. Sem isto o estado ficava preso e um
    // POP futuro do mesmo dedo perto do radar abria o mapa sozinho.
    if ((!radarWidget || !radarWidget->m_bEnabled) && type == 1 &&
        s_bRadarTouchDown && s_iRadarDownPointer == num) {
        s_bRadarTouchDown = false;
        s_iRadarDownPointer = -1;
    }

    // v1.23 auto-cura: input desligado sem teclado/dialogo/tab
    // abertos e flag presa (ex.: teclado fechado pelo sistema) --
    // religa em vez de engolir o toque para sempre. Era um dos
    // caminhos do "aperto andar/atirar/mirar/correr e nada".
    if (!pGame->IsGameInputEnabled() && pUI &&
        !(pUI->keyboard() && pUI->keyboard()->visible()) &&
        !(pUI->dialog() && pUI->dialog()->visible()) &&
        true)
    {
        pGame->EnableGameInput(true);
    }

    if (pGame->IsGameInputEnabled())

        AND_TouchEvent(type, num, posX, posY);

    else

        AND_TouchEvent(1, num, posX, posY); // v1.28 pop do dedo certo NA POSICAO REAL (0,0 nao soltava o widget do joystick: boneco preso andando sozinho)

}



uint32_t (*CPed__GetWeaponSkill)(CPedGTA *thiz, uint32_t weaponType);

uint32_t CPed__GetWeaponSkill_hook(CPedGTA *thiz, uint32_t weaponType)

{

    bool bWeaponSkillStored = false;



    dwCurPlayerActor = thiz;

    byteInternalPlayer = CWorld::PlayerInFocus;

    byteCurPlayer = FindPlayerNumFromPedPtr(dwCurPlayerActor);



    if(dwCurPlayerActor && byteCurPlayer != 0 && CWorld::PlayerInFocus == 0)

    {

        GameStoreLocalPlayerSkills();

        GameSetRemotePlayerSkills(byteCurPlayer);

        bWeaponSkillStored = true;

    }



    uint32_t result = 2; // Hitman level by default for proper weapon holding stance

    if (CPed__GetWeaponSkill) {

        result = CPed__GetWeaponSkill(thiz, weaponType);

        if (result < 2) result = 2;

    }



    if(bWeaponSkillStored)

    {

        GameSetLocalPlayerSkills();

        bWeaponSkillStored = false;

    }



    return result;

}



/* =============================================================================== */



extern CPlayerPed* g_pCurrentFiredPed;

extern BULLET_DATA* g_pCurrentBulletData;



extern int g_iLagCompensationMode;



void SendBulletSync(CVector *vecOrigin, CVector *vecEnd, CVector *vecPos, CEntityGTA **ppEntity)

{

    BULLET_DATA bulletData;

    memset(&bulletData, 0, sizeof(BULLET_DATA));



    bulletData.vecOrigin.x = vecOrigin->x;

    bulletData.vecOrigin.y = vecOrigin->y;

    bulletData.vecOrigin.z = vecOrigin->z;



    bulletData.vecPos.x = vecPos->x;

    bulletData.vecPos.y = vecPos->y;

    bulletData.vecPos.z = vecPos->z;



    if(ppEntity)

    {

        static CEntityGTA *pEntity;

        pEntity = *ppEntity;

        if(pEntity)

        {

            if(pEntity)

            {

                if(g_iLagCompensationMode =! 0)

                {

                    bulletData.vecOffset.x = vecPos->x - pEntity->m_matrix->m_pos.x;

                    bulletData.vecOffset.y = vecPos->y - pEntity->m_matrix->m_pos.y;

                    bulletData.vecOffset.z = vecPos->z - pEntity->m_matrix->m_pos.z;

                }

                else

                {

                    static RwMatrix mat1;

                    memset(&mat1, 0, sizeof(mat1));



                    static RwMatrix mat2;

                    memset(&mat2, 0, sizeof(mat2));

                    auto entMat = pEntity->GetMatrix().ToRwMatrix();

                    RwMatrixOrthoNormalize(reinterpret_cast<RwMatrix *>(&mat2), &entMat);

                    RwMatrixInvert(&mat1, &mat2);

                    ProjectMatrix(&bulletData.vecOffset, reinterpret_cast<CMatrix *>(&mat1), vecPos);

                }

            }



            bulletData.pEntity = pEntity;

        }

    }



    pGame->FindPlayerPed()->ProcessBulletData(&bulletData);

}



extern bool g_customFire;



uint32_t(*CWeapon__FireInstantHit)(CWeapon* thiz, CPedGTA* pFiringEntity, CVector* vecOrigin, CVector* muzzlePosn, CEntityGTA* targetEntity,

                                   CVector* target, CVector* originForDriveBy, bool arg6, bool muzzle);

uint32_t CWeapon__FireInstantHit_hook(CWeapon* thiz, CPedGTA* pFiringEntity, CVector* vecOrigin, CVector* muzzlePosn, CEntityGTA* targetEntity,

                                      CVector* target, CVector* originForDriveBy, bool arg6, bool muzzle)

{

    FLog("[WEAPON] FireInstantHit called - pFiringEntity: %p, targetEntity: %p", pFiringEntity, targetEntity);



    if (pNetGame && pNetGame->GetPlayerPool()->GetLocalPlayer()->GetPlayerPed()->m_pPed)		// CWeapon::Fire

    {

        		if(pFiringEntity != GamePool_FindPlayerPed())

        		{

        			FLog("[WEAPON] Not local player, returning muzzle");

        			return muzzle;

        		}        FLog("[WEAPON] Local player firing!");



        if(pNetGame)

        {

            pNetGame->GetPlayerPool()->ApplyCollisionChecking();

        }



        if(pGame)

        {

            CPlayerPed *pPlayerPed = pGame->FindPlayerPed();

            if(pPlayerPed)

            {

                FLog("[WEAPON] Calling FireInstant()");

                pPlayerPed->FireInstant();

            }

            else

            {

                FLog("[WEAPON] ERROR: pPlayerPed is NULL!");

            }

        }



        if(pNetGame)

        {

            pNetGame->GetPlayerPool()->ResetCollisionChecking();

        }



        return muzzle;

    }



    FLog("[WEAPON] Calling original FireInstantHit");

    return CWeapon__FireInstantHit(thiz, pFiringEntity, vecOrigin, muzzlePosn, targetEntity,

                                   target, originForDriveBy, arg6, muzzle);

}





bool g_bForceWorldProcessLineOfSight = false;

uint32_t (*CWeapon__ProcessLineOfSight)(CVector *vecOrigin, CVector *vecEnd, CVector *vecPos, CPedGTA **ppEntity, CWeapon *pWeaponSlot, CPedGTA **ppEntity2, bool b1, bool b2, bool b3, bool b4, bool b5, bool b6, bool b7);

uint32_t CWeapon__ProcessLineOfSight_hook(CVector *vecOrigin, CVector *vecEnd, CVector *vecPos, CPedGTA **ppEntity, CWeapon *pWeaponSlot, CPedGTA **ppEntity2, bool b1, bool b2, bool b3, bool b4, bool b5, bool b6, bool b7)

{

    uintptr_t dwRetAddr = 0;

    GET_LR(dwRetAddr);



    FLog("dwRetAddr CWeapon__ProcessLineOfSight_hook 0x%llx", dwRetAddr);

#if VER_x32

    if(dwRetAddr >= 0x005DC178 && dwRetAddr <= 0x005DD684)

		g_bForceWorldProcessLineOfSight = true;

#else

    if(dwRetAddr >= 0x701494 && dwRetAddr <= 0x702B18)

        g_bForceWorldProcessLineOfSight = true;

#endif



    return CWeapon__ProcessLineOfSight(vecOrigin, vecEnd, vecPos, ppEntity, pWeaponSlot, ppEntity2, b1, b2, b3, b4, b5, b6, b7);

}



uint32_t(*CWorld__ProcessLineOfSight)(CVector*, CVector*, CColPoint *colPoint, CEntityGTA**, bool, bool, bool, bool, bool, bool, bool, bool);

uint32_t CWorld__ProcessLineOfSight_hook(CVector* vecOrigin, CVector* vecEnd, CColPoint *colPoint, CEntityGTA** ppEntity,

                                         bool b1, bool b2, bool b3, bool b4, bool b5, bool b6, bool b7, bool b8)

{

    uintptr_t dwRetAddr = 0;

    GET_LR(dwRetAddr);



    if(dwRetAddr == (VER_x32 ? 0x005dd0b0 + 1 : 0x70253C) || g_bForceWorldProcessLineOfSight)

    {

        g_bForceWorldProcessLineOfSight = false;

        static CVector vecPosPlusOffset;



        if (g_iLagCompensationMode != 2)

        {

            if (g_pCurrentFiredPed != pGame->FindPlayerPed())

            {

                if (g_pCurrentBulletData && g_pCurrentBulletData->pEntity)

                {

                    if (*(uintptr_t*)(g_pCurrentBulletData->pEntity) != g_libGTASA+(VER_x32 ? 0x667D18:0x8300A0)) // CPlaceable

                    {

                        if (g_iLagCompensationMode)

                        {

                            vecPosPlusOffset.x = g_pCurrentBulletData->pEntity->GetPosition().x + g_pCurrentBulletData->vecOffset.x;

                            vecPosPlusOffset.y = g_pCurrentBulletData->pEntity->GetPosition().y + g_pCurrentBulletData->vecOffset.y;

                            vecPosPlusOffset.z = g_pCurrentBulletData->pEntity->GetPosition().z + g_pCurrentBulletData->vecOffset.z;

                        }

                        else

                        {

                            ProjectMatrix((CVector*)&vecPosPlusOffset, &g_pCurrentBulletData->pEntity->GetMatrix(), &g_pCurrentBulletData->vecOffset);

                        }



                        vecEnd->x = vecPosPlusOffset.x - vecOrigin->x + vecPosPlusOffset.x;

                        vecEnd->y = vecPosPlusOffset.y - vecOrigin->y + vecPosPlusOffset.y;

                        vecEnd->z = vecPosPlusOffset.z - vecOrigin->z + vecPosPlusOffset.z;

                    }

                }

            }

        }



        uint32_t result = CWorld__ProcessLineOfSight(vecOrigin, vecEnd, colPoint, ppEntity, b1, b2, b3, b4, b5, b6, b7, b8);



        if (g_iLagCompensationMode == 2)

        {

            if (g_pCurrentFiredPed == pGame->FindPlayerPed())

                SendBulletSync(vecOrigin, vecEnd, reinterpret_cast<CVector *>(colPoint), (CEntityGTA **) ppEntity);



            return result;

        }



        if (g_pCurrentFiredPed)

        {

            if (g_pCurrentFiredPed != pGame->FindPlayerPed())

            {

                if (g_pCurrentBulletData)

                {

                    if (g_pCurrentBulletData->pEntity == nullptr)

                    {

                        CPedGTA* pLocalPed = GamePool_FindPlayerPed();

                        if (*ppEntity == GamePool_FindPlayerPed() ||

                            pLocalPed->IsInVehicle() && *ppEntity == pLocalPed->pVehicle)

                        {

                            result = 0;

                            *ppEntity = nullptr;

                            colPoint->m_vecPoint.x = 0.0f;

                            colPoint->m_vecPoint.y = 0.0f;

                            colPoint->m_vecPoint.z = 0.0f;

                            return result;

                        }

                    }

                }

            }

            else {

                SendBulletSync(vecOrigin, vecEnd, reinterpret_cast<CVector *>(colPoint), (CEntityGTA **)ppEntity);

            }

        }



        return result;

    }



    return CWorld__ProcessLineOfSight(vecOrigin, vecEnd, colPoint, ppEntity, b1, b2, b3, b4, b5, b6, b7, b8);

}

// 0.3.7

uint32_t(*CWeapon__FireSniper)(CWeapon* thiz, CPedGTA* pFiringEntity, CEntityGTA* victim, CVector* target);

uint32_t CWeapon__FireSniper_hook(CWeapon* thiz, CPedGTA* pFiringEntity, CEntityGTA* victim, CVector* target)

{

    		if (pFiringEntity == GamePool_FindPlayerPed())

    		{

    			if (pGame)

    			{

    				CPlayerPed* pPlayerPed = pGame->FindPlayerPed();

    				if (pPlayerPed) {

    					pPlayerPed->FireInstant();

    				}

    			}

    		}

    	

    		return true;}

// 0.3.7

bool(*CBulletInfo_AddBullet)(CEntityGTA* creator, int weaponType, CVector pos, CVector velocity);

bool CBulletInfo_AddBullet_hook(CEntityGTA* creator, int weaponType, CVector pos, CVector velocity)

{

    velocity.x *= 50.0f;

    velocity.y *= 50.0f;

    velocity.z *= 50.0f;



    CBulletInfo_AddBullet(creator, weaponType, pos, velocity);



    // CBulletInfo::Update

    CHook::CallFunction<void>("_ZN11CBulletInfo6UpdateEv");

    return true;

}



#pragma pack(push, 1)

struct CPedDamageResponseCalculator

{

    CPedGTA* m_pDamager;

    float m_fDamageFactor;

    int m_pedPieceType;

    int m_weaponType;

};

#pragma pack(pop)

// 0.3.7

bool ComputeDamageResponse(CPedDamageResponseCalculator* calculator, CPedGTA* pPed)

{

    CPedGTA* pGamePed = GamePool_FindPlayerPed();

    bool isLocalPed = false;



    if (!pNetGame) return false;



    CPedGTA* pDamager = calculator->m_pDamager;

    if (pDamager != pGamePed && IsValidGamePed(pGamePed)) /* CCivilianPed */

        return true;



    if (pPed == pGamePed) {

        isLocalPed = true;

    }

    else if (pDamager != pGamePed) {

        return false;

    }



    CPlayerPool* pPlayerPool = pNetGame->GetPlayerPool();

    CLocalPlayer* pLocalPlayer = pPlayerPool->GetLocalPlayer();

    PLAYERID PlayerID;



    if (isLocalPed)

    {

        PlayerID = FindPlayerIDFromGtaPtr(pDamager);

        pLocalPlayer->SendTakeDamageEvent(PlayerID,

                                          calculator->m_fDamageFactor,

                                          calculator->m_weaponType,

                                          calculator->m_pedPieceType);

    }

    else

    {

        PlayerID = FindPlayerIDFromGtaPtr(pPed);

        if (PlayerID != INVALID_PLAYER_ID)

        {

            pLocalPlayer->SendGiveDamageEvent(PlayerID,

                                              calculator->m_fDamageFactor,

                                              calculator->m_weaponType,

                                              calculator->m_pedPieceType);

            if (pPlayerPool->GetAt(PlayerID)->IsNPC())

                return true;

        }

        else

        {

            PLAYERID ActorID = FindActorIDFromGtaPtr(pPed);

            if (ActorID != INVALID_PLAYER_ID) {

                pLocalPlayer->SendGiveDamageEvent(ActorID,

                                                  calculator->m_fDamageFactor,

                                                  calculator->m_weaponType,

                                                  calculator->m_pedPieceType);

                return true;

            }

        }

    }





    // :check_friendly_fire

    if (!pNetGame->m_pNetSet->bFriendlyFire)

        return false;

    uint8_t byteTeam = pPlayerPool->GetLocalPlayer()->m_byteTeam;

    if (byteTeam == NO_TEAM ||

        PlayerID == INVALID_PLAYER_ID ||

        pPlayerPool->GetAt(PlayerID)->m_byteTeam != byteTeam) {

        return false;

    }



    return true;

}



// 0.3.7

void (*CPedDamageResponseCalculator__ComputeDamageResponse)(CPedDamageResponseCalculator* thiz, CPedGTA* pPed, uintptr_t* a3, uint32_t a4);

void CPedDamageResponseCalculator__ComputeDamageResponse_hook(CPedDamageResponseCalculator* thiz, CPedGTA* pPed, uintptr_t *a3, uint32_t a4)

{

    if (thiz == nullptr || pPed == nullptr || a3 == nullptr) return;



    if (ComputeDamageResponse(thiz, pPed))

        return;



    CPedDamageResponseCalculator__ComputeDamageResponse(thiz, pPed, a3, a4);

}



#include "CFirstPersonCamera.hpp"

#include "CHandlingDefault.h"



void (*CCam__Process)(uintptr_t thiz);



void CCam__Process_hook(uintptr_t thiz)

{

    if (!CFirstPersonCamera::IsEnabled()) {

        CCam__Process(thiz);

        return;

    }



    CVector vecSavedSpeed;

    CVehicle* pVeh = nullptr;



    float v6 = *(float*)(g_libGTASA + (VER_x32 ? 0x6A9FD0 : 0x8855D4));



    if (pNetGame && (*(uint16_t*)(thiz + 14) == 16 || *(uint16_t*)(thiz + 14) == 18)) {

        if (auto playerPool = pNetGame->GetPlayerPool()) {

            if (auto localPlayer = playerPool->GetLocalPlayer()) {

                CPlayerPed* pPed = localPlayer->GetPlayerPed();

                CVehicleGTA* contactVeh = (CVehicleGTA*)pPed->GetEntityUnderPlayer();

                    VEHICLEID vehicleId = pNetGame->GetVehiclePool()->FindIDFromGtaPtr(contactVeh);

                CVehicle* pVeh = pNetGame->GetVehiclePool()->GetAt(vehicleId);



                if (pVeh && pVeh->m_pVehicle) {

                    CVector vecSavedSpeed = pVeh->m_pVehicle->m_vecMoveSpeed;



                    pVeh->m_pVehicle->m_vecMoveSpeed.x *= 6.0f;

                    pVeh->m_pVehicle->m_vecMoveSpeed.y *= 6.0f;

                    pVeh->m_pVehicle->m_vecMoveSpeed.z *= 6.0f;



                    CCam__Process(thiz);



                    pVeh->m_pVehicle->m_vecMoveSpeed = vecSavedSpeed;



                    *(float*)(g_libGTASA + (VER_x32 ? 0x6A9FD0 : 0x8855D4)) = 200.0f;

                }

            }

        }

    }



    CCam__Process(thiz);



    if (pVeh && pVeh->m_pVehicle) {

        pVeh->m_pVehicle->m_vecMoveSpeed = vecSavedSpeed;

        *(float*)(g_libGTASA + (VER_x32 ? 0x6A9FD0 : 0x8855D4)) = v6;

    }



    if (*(uint16_t*)(thiz + 14) == 4 || *(uint16_t*)(thiz + 14) == 53) {

        if (auto playerPool = pNetGame->GetPlayerPool()) {

            if (auto localPlayer = playerPool->GetLocalPlayer()) {

                CPlayerPed* pPed = localPlayer->GetPlayerPed();

                if (pPed) {

#if VER_x32

                    *(uint32_t*)(g_libGTASA + 0x00951FA8 + 120) = 0xFFFFFFFF;

                    *(uint32_t*)(g_libGTASA + 0x00951FA8 + 124) = 0xFFFFFFFF;

                    *(uint8_t*)(g_libGTASA + 0x00951FA8 + 40) = 0;

#else

                    *(uint32_t*)(g_libGTASA + 0xBBA8D0 + 128) = 0xFFFFFFFFFFFFFFFFLL;

                    *(uint8_t*)(g_libGTASA + 0xBBA8D0 + 48) = 0;

#endif

                    CFirstPersonCamera::ProcessCameraOnFoot(thiz, pPed);

                }

            }

        }

    }



    if (*(uint16_t*)(thiz + 14) == 16 || *(uint16_t*)(thiz + 14) == 18) {

        if (auto playerPool = pNetGame->GetPlayerPool()) {

            if (auto localPlayer = playerPool->GetLocalPlayer()) {

                CPlayerPed* pPed = localPlayer->GetPlayerPed();

                if (pPed) {

#if VER_x32

                    *(uint32_t*)(g_libGTASA + 0x00951FA8 + 120) = 0xFFFFFFFF;

                    *(uint32_t*)(g_libGTASA + 0x00951FA8 + 124) = 0xFFFFFFFF;

                    *(uint8_t*)(g_libGTASA + 0x00951FA8 + 40) = 0;

#else

                    *(uint32_t*)(g_libGTASA + 0xBBA8D0 + 128) = 0xFFFFFFFFFFFFFFFFLL;

                    *(uint8_t*)(g_libGTASA + 0xBBA8D0 + 48) = 0;

#endif

                    CFirstPersonCamera::ProcessCameraInVeh(thiz, pPed, pVeh);

                }

            }

        }

    }

}



static char szLastBufferedName[40];

int (*cHandlingDataMgr__FindExactWord)(uintptr_t *thiz, char* line, char* nameTable, int entrySize, int entryCount);

int cHandlingDataMgr__FindExactWord_hook(uintptr_t *thiz, char* line, char* nameTable, int entrySize, int entryCount)

{

    strncpy(&szLastBufferedName[0], line, entrySize);

    Log("Handling Data: line %s, nameTable %s, entrySize %d, entryCount %d", line, nameTable, entrySize, entryCount);

    return cHandlingDataMgr__FindExactWord(thiz, line, nameTable, entrySize, entryCount);

}



void cHandlingDataMgr__ConvertDataToGameUnits(uintptr_t *thiz, tHandlingData* handling)

{



    int32_t iHandling = ((int(*)(uintptr_t*, const char*))(g_libGTASA + (VER_x32 ? 0x00570D28 + 1 : 0x693378)))(thiz, &szLastBufferedName[0]);



    if(!CHandlingDefault::bIsSlotUsed[iHandling])

    {

        CHandlingDefault::FillDefaultHandling((uint16_t)iHandling, handling);

    }



    (( void (*)(uintptr_t*, tHandlingData* handling))(g_libGTASA + (VER_x32 ? 0x00570DC8 + 1 : 0x69343C)))(thiz, handling);

}



int g_iCounterVehicleCamera = 0;

int (*CPad__CycleCameraModeDownJustDown)(void*);

int CPad__CycleCameraModeDownJustDown_hook(void* thiz)

{

    CPedGTA* pPed = GamePool_FindPlayerPed();

    if (!pPed)

        return 0;



    static uint32_t lastTick = GetTickCount();

    bool bPressed = false;



    if (bIsTouchCameraButt && GetTickCount() - lastTick >= 250)

    {

        bIsTouchCameraButt = false;

        bPressed = true;

        lastTick = GetTickCount();

    }



    if (pPed->bInVehicle)

    {

        if (bPressed)

        {

            g_iCounterVehicleCamera++;

        }



        if (g_iCounterVehicleCamera == 6)

        {

            CFirstPersonCamera::SetEnabled(true);

            return 0;

        }

        else if (g_iCounterVehicleCamera >= 7)

        {

            g_iCounterVehicleCamera = 0;

            CFirstPersonCamera::SetEnabled(false);

            return 1;

        }

        else

        {

            CFirstPersonCamera::SetEnabled(false);

        }



        return bPressed;

    }



    return 0;

}



#include "CFPSFix.h"

#include "ES2VertexBuffer.h"

#include "RQ_Commands.h"

#include "Pickups.h"

#include "TimeCycle.h"

#include "game/Pipelines/CustomCar/CustomCarEnvMapPipeline.h"

#include "game/Pipelines/CustomBuilding/CustomBuildingDNPipeline.h"

#include "COcclusion.h"

#include "RealTimeShadowManager.h"

#include "game/Widgets/WidgetGta.h"



static constexpr float ar43 = 4.0f/3.0f;

float *ms_fAspectRatio;

void (*DrawCrosshair)(uintptr_t* thiz);

void DrawCrosshair_hook(uintptr_t* thiz)

{

    float save1 = CCamera::m_f3rdPersonCHairMultX;

    CCamera::m_f3rdPersonCHairMultX = 0.530f - (*ms_fAspectRatio - ar43) * 0.01125f;



    float save2 = CCamera::m_f3rdPersonCHairMultY;

    CCamera::m_f3rdPersonCHairMultY = 0.400f + (*ms_fAspectRatio - ar43) * 0.03600f;



    DrawCrosshair(thiz);



    CCamera::m_f3rdPersonCHairMultX = save1;

    CCamera::m_f3rdPersonCHairMultY = save2;

}



CVector& (*FindPlayerSpeed)(int a1);

CVector& FindPlayerSpeed_hook(int a1)

{

    uintptr_t dwRetAddr = 0;

    __asm__ volatile ("mov %0, lr":"=r" (dwRetAddr));

    dwRetAddr -= g_libGTASA;



    if(dwRetAddr == 0x43E1F6 + 1)

    {

        if(pNetGame)

        {

            CPlayerPed *pPlayerPed = pGame->FindPlayerPed();

            if(pPlayerPed &&

               pPlayerPed->IsInVehicle() &&

               pPlayerPed->IsAPassenger())

            {

                CVector vec = CVector(-1.0f);

                return vec;

            }

        }

    }



    return FindPlayerSpeed(a1);

}



int (*RwFrameAddChild)(int a1, int a2);

int RwFrameAddChild_hook(int a1, int a2)

{

    if(a1 == 0 || a2 == 0) return 0;

    return RwFrameAddChild(a1, a2);

}



int (*CTextureDatabaseRuntime__GetEntry)(uintptr_t thiz, const char* a2, bool* a3);

int CTextureDatabaseRuntime__GetEntry_hook(uintptr_t thiz, const char* a2, bool* a3)

{

    if (!thiz)

    {

        return -1;

    }

    return CTextureDatabaseRuntime__GetEntry(thiz, a2, a3);

}



uintptr_t (*CTxdStore__TxdStoreFindCB)(const char *a1);

uintptr_t CTxdStore__TxdStoreFindCB_hook(const char *a1)

{

    static char* texdbs[] = { "samp", "gta_int", "gta3" };

    for(auto &texdb : texdbs)

    {

        // TextureDatabaseRuntime::GetDatabase

        uintptr_t db_handle = ((uintptr_t (*)(const char *))(g_libGTASA+0x1EAC8C+1))(texdb);



        // TextureDatabaseRuntime::registered

        uint32_t unk_61B8D4 = *(uint32_t*)(g_libGTASA+0x6BD174+4);

        if(unk_61B8D4)

        {

            // TextureDatabaseRuntime::registered

            uintptr_t dword_61B8D8 = *(uintptr_t*)(g_libGTASA+0x6BD174+8);



            int index = 0;

            while(*(uint32_t*)(dword_61B8D8 + 4 * index) != db_handle)

            {

                if(++index >= unk_61B8D4)

                    goto GetTheTexture;

            }



            continue;

        }



        GetTheTexture:

        // TextureDatabaseRuntime::Register

        ((void (*)(int))(g_libGTASA+0x1E9BC8+1))(db_handle);



        // TextureDatabaseRuntime::GetTexture

        uintptr_t tex = ((uintptr_t (*)(const char *))(g_libGTASA+0x1E9C64+1))(a1);



        // TextureDatabaseRuntime::Unregister

        ((void (*)(int))(g_libGTASA+0x1E9C80+1))(db_handle);



        if(tex) return tex;

    }



    // RwTexDictionaryGetCurrent

    int current = ((int (*)(void))(g_libGTASA+0x1DBA64+1))();

    if(current)

    {

        while(true)

        {

            // RwTexDictionaryFindNamedTexture

            uintptr_t tex = ((int (*)(int, const char *))(g_libGTASA+0x1DB9B0+1))(current, a1);

            if(tex) return tex;



            // CTxdStore::GetTxdParent

            current = ((int (*)(int))(g_libGTASA+0x5D428C+1))(current);

            if(!current) return 0;

        }

    }



    return 0;

}



int (*CCustomRoadsignMgr_RenderRoadsignAtomic)(int a1, int a2);

int CCustomRoadsignMgr_RenderRoadsignAtomic_hook(int a1, int a2)

{

    if ( a1 )

        return CCustomRoadsignMgr_RenderRoadsignAtomic(a1, a2);

}



int (*_RwTextureDestroy)(int a1);

int _RwTextureDestroy_hook(int a1)

{

    int result; // r0



    if ( (unsigned int)(a1 + 1) >= 2 )

        result = _RwTextureDestroy(a1);

    else

        result = 0;

    return result;

}



int (*CPed_UpdatePosition)(CPedGTA* a1);

int CPed_UpdatePosition_hook(CPedGTA* a1)

{

    int result; // r0



    if ( GamePool_FindPlayerPed() == a1 )

        result = CPed_UpdatePosition(a1);

    return result;

}



extern CJavaWrapper* pJavaWrapper;

void (*MainMenuScreen__OnExit)();

void MainMenuScreen__OnExit_hook()

{

    pGame->bIsGameExiting = true;



    pNetGame->GetRakClient()->Disconnect(0);



    pJavaWrapper->exitGame();

}



// Safe memory address check for 32-bit and 64-bit user-space pointers

static inline bool IsValidAddress(uintptr_t addr)

{

    if (VER_x32) {

        return (addr >= 0x1000 && addr <= 0xFFFFFF00);

    } else {

        return (addr >= 0x1000 && addr <= 0x00007FFFFFFFFFFFULL);

    }

}



// Safe dummy material to prevent SIGSEGV fault 0xb when mesh->material is null in 64-bit CCustomBuildingDNPipeline

static struct {

    void* texture;

    uint8_t r, g, b, a;

    uint32_t pad[8];

} s_SafeDefaultMaterial = { nullptr, 255, 255, 255, 255, {0} };



// Sanitizes ResEntry mesh materials and textures in-place.

// Never drops atomics or aborts rendering, ensuring world geometry is fully rendered.

static inline bool CheckResEntryValid(RwResEntry* resEntry, uint32_t flags)

{

    if (!resEntry || !IsValidAddress((uintptr_t)resEntry)) return false;

    uint32_t validFlag = flags & 0x84;



    if (VER_x32)

    {

        uint16_t size = *(uint16_t*)((uintptr_t)resEntry + 26);

        if (size > 2048) return true;

        if (size)

        {

            uintptr_t arr = (uintptr_t)resEntry + 28;

            for (int i = 0; i < size; i++)

            {

                uintptr_t mesh = arr + i * 56;

                uintptr_t validate = *(uintptr_t*)(mesh + 48);

                if (!validate || validate > 0xFFFFFF00 || validate < 0x1000) {

                    *(uintptr_t*)(mesh + 48) = (uintptr_t)&s_SafeDefaultMaterial;

                    continue;

                }

                if (validFlag) {

                    uintptr_t* v4 = *(uintptr_t**)validate;

                    if (!v4 || (uintptr_t)v4 > 0xFFFFFF00 || (uintptr_t)v4 < 0x1000) {

                        *(uintptr_t*)validate = 0;

                        continue;

                    }

                    uintptr_t tex = *(uintptr_t*)v4;

                    if (!tex || tex < 0x1000 || tex > 0xFFFFFF00) {

                        *(uintptr_t*)validate = 0;

                        continue;

                    }

                }

            }

        }

    }

    else

    {

        uint16_t size = *(uint16_t*)((uintptr_t)resEntry + 0x32);

        if (size > 2048) return true;

        if (size)

        {

            uintptr_t arr = (uintptr_t)resEntry + 0x34;

            for (int i = 0; i < size; i++)

            {

                uintptr_t mesh = arr + i * 0x58;

                uintptr_t validate = *(uintptr_t*)(mesh + 0x48);

                if (!validate || validate < 0x1000 || validate > 0x00007FFFFFFFFFFFULL) {

                    *(uintptr_t*)(mesh + 0x48) = (uintptr_t)&s_SafeDefaultMaterial;

                    continue;

                }

                if (validFlag) {

                    uintptr_t* v4 = *(uintptr_t**)validate;

                    if (!v4 || (uintptr_t)v4 < 0x1000 || (uintptr_t)v4 > 0x00007FFFFFFFFFFFULL) {

                        *(uintptr_t*)validate = 0;

                        continue;

                    }

                    uintptr_t tex = *(uintptr_t*)v4;

                    if (!tex || tex < 0x1000 || tex > 0x00007FFFFFFFFFFFULL) {

                        *(uintptr_t*)validate = 0;

                        continue;

                    }

                }

            }

        }

    }

    return true;

}



int (*CCustomBuildingPipeline__CustomPipeRenderCB)(RwResEntry* resEntry, uintptr_t object, uint8_t type, uint32_t flags);

int CCustomBuildingPipeline__CustomPipeRenderCB_hook(RwResEntry* resEntry, uintptr_t object, uint8_t type, uint32_t flags)

{

    if (!resEntry || !flags || !CCustomBuildingPipeline__CustomPipeRenderCB)

        return 0;



#if defined(ENABLE_RENDER_DIAGNOSTICS) || defined(DIAG_BUILD)

    g_RenderBreadcrumb.resEntryPtr = (uintptr_t)resEntry;

    g_RenderBreadcrumb.objectPtr = object;

    g_RenderBreadcrumb.pipeType = (uint32_t)type;

    g_RenderBreadcrumb.pipeFlags = flags;

    RpAtomic* pAtomic = (type == 1 && object && IsValidAddress(object)) ? (RpAtomic*)object : nullptr;

    g_RenderBreadcrumb.geometryPtr = pAtomic ? (uintptr_t)pAtomic->geometry : 0;

    if (resEntry && IsValidAddress((uintptr_t)resEntry)) {

        g_RenderBreadcrumb.numMeshes = *(uint16_t*)((uintptr_t)resEntry + (VER_x32 ? 26 : 0x32));

    }

    g_RenderBreadcrumb.pipeRenderCount++;

#endif



    CheckResEntryValid(resEntry, flags);



    return CCustomBuildingPipeline__CustomPipeRenderCB(resEntry, object, type, flags);

}



int (*CCustomCarEnvMapPipeline__CustomPipeRenderCB)(RwResEntry* resEntry, uintptr_t object, uint8_t type, uint32_t flags);

int CCustomCarEnvMapPipeline__CustomPipeRenderCB_hook(RwResEntry* resEntry, uintptr_t object, uint8_t type, uint32_t flags)

{

    if (!resEntry || !flags || !CCustomCarEnvMapPipeline__CustomPipeRenderCB)

        return 0;



#if defined(ENABLE_RENDER_DIAGNOSTICS) || defined(DIAG_BUILD)

    g_RenderBreadcrumb.resEntryPtr = (uintptr_t)resEntry;

    g_RenderBreadcrumb.objectPtr = object;

    g_RenderBreadcrumb.pipeType = (uint32_t)type;

    g_RenderBreadcrumb.pipeFlags = flags;

    RpAtomic* pAtomic = (type == 1 && object && IsValidAddress(object)) ? (RpAtomic*)object : nullptr;

    g_RenderBreadcrumb.geometryPtr = pAtomic ? (uintptr_t)pAtomic->geometry : 0;

    if (resEntry && IsValidAddress((uintptr_t)resEntry)) {

        g_RenderBreadcrumb.numMeshes = *(uint16_t*)((uintptr_t)resEntry + (VER_x32 ? 26 : 0x32));

    }

    g_RenderBreadcrumb.pipeRenderCount++;

#endif



    CheckResEntryValid(resEntry, flags);



    return CCustomCarEnvMapPipeline__CustomPipeRenderCB(resEntry, object, type, flags);

}



int (*rxOpenGLDefaultAllInOneRenderCB)(RwResEntry* resEntry, uintptr_t object, uint8_t type, uint32_t flags);

int rxOpenGLDefaultAllInOneRenderCB_hook(RwResEntry* resEntry, uintptr_t object, uint8_t type, uint32_t flags)

{

    if (!resEntry || !flags || !rxOpenGLDefaultAllInOneRenderCB)

        return 0;



#if defined(ENABLE_RENDER_DIAGNOSTICS) || defined(DIAG_BUILD)

    g_RenderBreadcrumb.resEntryPtr = (uintptr_t)resEntry;

    g_RenderBreadcrumb.objectPtr = object;

    g_RenderBreadcrumb.pipeType = (uint32_t)type;

    g_RenderBreadcrumb.pipeFlags = flags;

    RpAtomic* pAtomic = (type == 1 && object && IsValidAddress(object)) ? (RpAtomic*)object : nullptr;

    g_RenderBreadcrumb.geometryPtr = pAtomic ? (uintptr_t)pAtomic->geometry : 0;

    if (resEntry && IsValidAddress((uintptr_t)resEntry)) {

        g_RenderBreadcrumb.numMeshes = *(uint16_t*)((uintptr_t)resEntry + (VER_x32 ? 26 : 0x32));

    }

    g_RenderBreadcrumb.pipeRenderCount++;

#endif



    CheckResEntryValid(resEntry, flags);



    return rxOpenGLDefaultAllInOneRenderCB(resEntry, object, type, flags);

}



// 00677CB4

int (*CCustomBuildingDNPipeline__CustomPipeRenderCB)(RwResEntry* resEntry, uintptr_t object, uint8_t type, uint32_t flags);

int CCustomBuildingDNPipeline__CustomPipeRenderCB_hook(RwResEntry* resEntry, uintptr_t object, uint8_t type, uint32_t flags)

{

    if (!resEntry || !flags || !CCustomBuildingDNPipeline__CustomPipeRenderCB)

        return 0;



#if defined(ENABLE_RENDER_DIAGNOSTICS) || defined(DIAG_BUILD)

    g_RenderBreadcrumb.resEntryPtr = (uintptr_t)resEntry;

    g_RenderBreadcrumb.objectPtr = object;

    g_RenderBreadcrumb.pipeType = (uint32_t)type;

    g_RenderBreadcrumb.pipeFlags = flags;

    RpAtomic* pAtomic = (type == 1 && object && IsValidAddress(object)) ? (RpAtomic*)object : nullptr;

    g_RenderBreadcrumb.geometryPtr = pAtomic ? (uintptr_t)pAtomic->geometry : 0;

    if (resEntry && IsValidAddress((uintptr_t)resEntry)) {

        g_RenderBreadcrumb.numMeshes = *(uint16_t*)((uintptr_t)resEntry + (VER_x32 ? 26 : 0x32));

    }

    g_RenderBreadcrumb.pipeRenderCount++;

#endif



    CheckResEntryValid(resEntry, flags);



    return CCustomBuildingDNPipeline__CustomPipeRenderCB(resEntry, object, type, flags);

}



int (*_Z17RpMaterialDestroyP10RpMaterial)(uintptr_t mat);

int RpMaterialDestroy_hook(uintptr_t mat)

{

    if (mat) return _Z17RpMaterialDestroyP10RpMaterial(mat);

    return 1;

}



int (*CAnimManager_UncompressAnimation)(int result);

int CAnimManager_UncompressAnimation_hook(int result)

{

    if ( result )

        return CAnimManager_UncompressAnimation(result);

    return 0;

}

//  _Z16_rxPacketDestroyP8RxPacket

void (*rxPacketDestroy)(RxPacket* pkt);



void rxPacketDestroy_hook(RxPacket* pkt)

{

    if (!pkt) return;



    Log("rxPacketDestroy hooked");



    /*

    for (int i = 0; i < pkt->numClusters; i++) {

        auto& cl = pkt->clusters[i];

        cl.data = nullptr;

        cl.clusterRef = nullptr;

        cl.numAlloced = 0;

        cl.flags = 0;

    }

    */

    rxPacketDestroy(pkt);

}





extern VehicleAudioPropertiesStruct VehicleAudioProperties[20000];



void (*CRadar_ClearBlip)(uint32_t a2);

void CRadar_ClearBlip_hook(uint32_t a2)

{

    uintptr_t dwRetAddr = 0;

    GET_LR(dwRetAddr);



    if ((uint16_t)a2 > 249) {

        LOGI("[CRadar::ClearBlip]: Invalid blip ID (%d) called from 0x%X", (uint16_t)a2, dwRetAddr);

        return;

    }



    int32 raceBlipIndex = *(int32 *)(g_libGTASA + (VER_x32 ? 0x6E00BC : 0x8BE7E8));

    if (raceBlipIndex == a2) {

        GPS::Set(pGame->m_vecRaceCheckpointPos, pGame->m_bRaceCheckpointsEnabled);

    }



    CRadar_ClearBlip(a2);

}



bool m_bUseSquareRadar = false; // todo: move to settings.ini

void(*DrawRadarMask)();

void DrawRadarMask_hook()

{

    CHook::UnFuck(g_libGTASA + (VER_x32? 0x444510 : 0x710A20));

    if(m_bUseSquareRadar)

        *(float*)(g_libGTASA + (VER_x32? 0x444510 : 0x710A20)) = 0.0001f;

    else

        *(float*)(g_libGTASA + (VER_x32? 0x444510 : 0x710A20)) = 1.5708f;



    DrawRadarMask();

#if !VER_x32

    *(float*)(g_libGTASA + 0x710A20) = 1.5708f;

#endif

}



float (*CRadar__LimitRadarPoint)(float* pos);

float CRadar__LimitRadarPoint_hook(float* pos)

{

    float r, angle;

    r = sqrtf(pos[0] * pos[0] + pos[1] * pos[1]);



    if (m_bUseSquareRadar)

    {

        if (r > 1.0)

        {

            if (pos[0] > -1.0f && pos[0] < 1.0f && pos[1] > -1.0f && pos[1] < 1.0f)

                r = 0.99f;

            else

            {

                angle = atan2f(pos[1], pos[0]) * 57.295779513f + 180.0f;

                if (angle <= 45.0f || angle > 315.0f)

                {

                    pos[0] = 1.0f;

                    pos[1] = sinf(angle / 57.295779513f) * 1.4142135623f;

                }

                else if (angle > 45 && angle <= 135)

                {

                    pos[0] = cosf(angle / 57.295779513f) * 1.4142135623f;

                    pos[1] = 1.0f;

                }

                else if (angle > 135 && angle <= 225)

                {

                    pos[0] = -1.0f;

                    pos[1] = sinf(angle / 57.295779513f) * 1.4142135623f;

                }

                else

                {

                    pos[0] = cosf(angle / 57.295779513f) * 1.4142135623f;

                    pos[1] = -1.0f;

                }



                pos[0] *= (-1.0f);

                pos[1] *= (-1.0f);

            }

        }

        return r;

    }



    return CRadar__LimitRadarPoint(pos);

}



int (*CRadar__DrawRadarSprite)(unsigned int iconID, float x, float y, unsigned int alpha);

int CRadar__DrawRadarSprite_hook(unsigned int iconID, float x, float y, unsigned int alpha)

{

    if(iconID == 4)

    {

        return 0;

    }

    return CRadar__DrawRadarSprite(iconID, x, y, alpha);

}



/* =============================================================================== */



void ReadSettingFile();

void ApplyFPSPatch(uint8_t fps);

void (*NvUtilInit)();

void NvUtilInit_hook()

{

    FLog("NvUtilInit");



    NvUtilInit();



    g_pszStorage = (char*)(g_libGTASA + (VER_x32 ? 0x6D687C : 0x8B46A8)); // StorageRootBuffer



    ReadSettingFile();



    ApplyFPSPatch(pSettings ? (uint8_t)pSettings->Get().iFPSCount : (uint8_t)60);

}



struct stFile

{

    int isFileExist;

    FILE *f;

};



char lastFile[123];



stFile* NvFOpen(const char* r0, const char* r1, int r2, int r3)

{

    strcpy(lastFile, r1);



    static char path[255]{};

    memset(path, 0, sizeof(path));



    sprintf(path, "%s%s", g_pszStorage, r1);



    // ----------------------------

    if(!strncmp(r1+12, "mainV1.scm", 10))

    {

        sprintf(path, "%sSAMP/main.scm", g_pszStorage);

        FLog("Loading %s", path);

    }

    // ----------------------------

    if(!strncmp(r1+12, "SCRIPTV1.IMG", 12))

    {

        sprintf(path, "%sSAMP/script.img", g_pszStorage);

        FLog("Loading script.img..");

    }

    // ----------------------------

    if(!strncmp(r1, "DATA/PEDS.IDE", 13))

    {

        sprintf(path, "%sSAMP/peds.ide", g_pszStorage);

        FLog("Loading peds.ide..");

    }

    // ----------------------------

    if(!strncmp(r1, "DATA/VEHICLES.IDE", 17))

    {

        sprintf(path, "%sSAMP/vehicles.ide", g_pszStorage);

        FLog("Loading vehicles.ide..");

    }



    if (!strncmp(r1, "DATA/GTA.DAT", 12))

    {

        sprintf(path, "%sSAMP/gta.dat", g_pszStorage);

        FLog("Loading gta.dat..");

    }



    if (!strncmp(r1, "DATA/HANDLING.CFG", 17))

    {

        sprintf(path, "%sSAMP/handling.cfg", g_pszStorage);

        FLog("Loading handling.cfg..");

    }



    if (!strncmp(r1, "DATA/WEAPON.DAT", 15))

    {

        sprintf(path, "%sSAMP/weapon.dat", g_pszStorage);

        FLog("Loading weapon.dat..");

    }



    if (!strncmp(r1, "DATA/FONTS.DAT", 15))

    {

        sprintf(path, "%sdata/fonts.dat", g_pszStorage);

        FLog("Loading weapon.dat..");

    }



    if (!strncmp(r1, "DATA/PEDSTATS.DAT", 15))

    {

        sprintf(path, "%sdata/pedstats.dat", g_pszStorage);

        FLog("Loading weapon.dat..");

    }



    if (!strncmp(r1, "DATA/TIMECYC.DAT", 15))

    {

        sprintf(path, "%sdata/timecyc.dat", g_pszStorage);

        FLog("Loading weapon.dat..");

    }



    if (!strncmp(r1, "DATA/POPCYCLE.DAT", 15))

    {

        sprintf(path, "%sdata/popcycle.dat", g_pszStorage);

        FLog("Loading weapon.dat..");

    }



#if VER_x32

    auto *st = (stFile*)malloc(8);

#else

    auto *st = (stFile*)malloc(0x10);

#endif

    st->isFileExist = false;



    FILE *f  = fopen(path, "rb");



    if(f)

    {

        st->isFileExist = true;

        st->f = f;

        return st;

    }

    else

    {

        FLog("NVFOpen hook | Error: file not found (%s)", path);

        free(st);

        return nullptr;

    }

}



bool g_bPlaySAMP = false;



void MainMenu_OnStartSAMP()

{

    if(g_bPlaySAMP) return;



    //InitInMenu();

    pGame->StartGame();



    // StartGameScreen::OnNewGameCheck()

    (( void (*)())(g_libGTASA + (VER_x32 ? 0x002A7270 + 1 : 0x365EA0)))();



    g_bPlaySAMP = true;

}



unsigned int (*MainMenuScreen__Update)(uintptr_t thiz, float a2);

unsigned int MainMenuScreen__Update_hook(uintptr_t thiz, float a2)

{

    unsigned int ret = MainMenuScreen__Update(thiz, a2);

    MainMenu_OnStartSAMP();

    return ret;

}



void (*StartGameScreen__OnNewGameCheck)();

void StartGameScreen__OnNewGameCheck_hook()

{

    // отключить кнопку начать игру

    if(g_bPlaySAMP)

        return;



}



static bool IsAnimGroupLoaded(int animGroup)

{

    if (animGroup < 0)

        return false;



    if (CAnimManager::ms_aAnimAssocGroups && animGroup < CAnimManager::ms_numAnimAssocDefinitions) {

        if (CAnimManager::ms_aAnimAssocGroups[animGroup].m_pAssociations)

            return true;

    }



    uintptr_t gotAddr = g_libGTASA + (VER_x32 ? 0x00677F80 : 0x84DF30);

    uintptr_t pVar = *(uintptr_t*)gotAddr;

    if (pVar) {

        uintptr_t pGroups = *(uintptr_t*)pVar;

        if (pGroups) {

            uintptr_t group = pGroups + (size_t)animGroup * (VER_x32 ? 0x14 : 0x20);

            uintptr_t pAssocs = *(uintptr_t*)(group + (VER_x32 ? 0x04 : 0x08));

            if (pAssocs)

                return true;

        }

    }



    return false;

}



void (*CTaskSimpleUseGun__RemoveStanceAnims)(uintptr* thiz, void* ped, float a3);

void CTaskSimpleUseGun__RemoveStanceAnims_hook(uintptr* thiz, void* ped, float a3)

{

    if (!thiz || !CTaskSimpleUseGun__RemoveStanceAnims)

        return;



#if VER_x32

    uintptr_t m_pAnim = *(uintptr_t*)((uintptr_t)thiz + 0x2c);

    if (m_pAnim) {

        if (!*(uintptr_t*)(m_pAnim + 0x14))

            return;

    }

#else

    uintptr_t m_pAnim = *(uintptr_t*)((uintptr_t)thiz + 0x40);

    if (m_pAnim) {

        if (!*(uintptr_t*)(m_pAnim + 0x28))

            return;

    }

#endif

    CTaskSimpleUseGun__RemoveStanceAnims(thiz, ped, a3);

}



void (*CTaskSimpleUseGun__StartAnim)(uintptr_t* thiz, void* ped) = nullptr;

void CTaskSimpleUseGun__StartAnim_hook(uintptr_t* thiz, void* ped)

{

    if (!thiz || !ped || !CTaskSimpleUseGun__StartAnim)

        return;



    uintptr_t pWeaponInfo = *(uintptr_t*)((uintptr_t)thiz + (VER_x32 ? 0x30 : 0x48));

    if (pWeaponInfo) {

        int animGroup = *(int*)(pWeaponInfo + 0x1c);

        if (animGroup >= 0 && !IsAnimGroupLoaded(animGroup)) {

            // Weapon animations not loaded yet.

            // Skipping StartAnim until streaming loads the IFP prevents the fatal

            // SIGSEGV crash inside CAnimManager::BlendAnimation (fault 0x1c0e).

            return;

        }

    }



    CTaskSimpleUseGun__StartAnim(thiz, ped);

}



CAnimBlendAssociation* (*CAnimManager__BlendAnimation2)(RpClump* clump, AssocGroupId groupId, AnimationId animId, float clumpAssocBlendData) = nullptr;

CAnimBlendAssociation* CAnimManager__BlendAnimation2_hook(RpClump* clump, AssocGroupId groupId, AnimationId animId, float clumpAssocBlendData)

{

    if (!clump || !CAnimManager__BlendAnimation2)

        return nullptr;



    if (!IsAnimGroupLoaded((int)groupId))

        return nullptr;



    return CAnimManager__BlendAnimation2(clump, groupId, animId, clumpAssocBlendData);

}



void (*CAnimBlendAssociation__SetFinishCallback)(void* thiz, void (*callback)(void*, void*), void* data) = nullptr;

void CAnimBlendAssociation__SetFinishCallback_hook(void* thiz, void (*callback)(void*, void*), void* data)

{

    if (!thiz)

        return;

    if (CAnimBlendAssociation__SetFinishCallback)

        CAnimBlendAssociation__SetFinishCallback(thiz, callback, data);

}



int (*CCollision__ProcessVerticalLine)(const void *a1, const void *a2, void *a3, void *a4, float *a5, bool a6, bool a7, void *a8);

int CCollision__ProcessVerticalLine_hook(const void *a1, const void *a2, void *a3, void *a4, float *a5, bool a6, bool a7, void *a8)

{

    int result;

    if (a3 && CCollision__ProcessVerticalLine)

        result = CCollision__ProcessVerticalLine(a1, a2, a3, a4, a5, a6, a7, a8);

    else

        result = 0;

    return result;

}



int(*CUpsideDownCarCheck__IsCarUpsideDown)(int, int);

int CUpsideDownCarCheck__IsCarUpsideDown_hook(int a1, int a2)

{

    /* Passengers leave the vehicle out of fear if it overturns */



    return 0;

}



int (*CTaskSimpleGetUp__ProcessPed)(uintptr_t* thiz, CPedGTA* ped);

int CTaskSimpleGetUp__ProcessPed_hook(uintptr_t* thiz, CPedGTA* ped)

{

    //return false;

    if(!ped)return 0;

    int res = 0;

    try {

        res = CTaskSimpleGetUp__ProcessPed(thiz, ped);

    }

    catch(...) {

        return 0;

    }



    return res;

}



int64 getmip()

{

    return 1;

}



uint64_t* RQCommand_rqSetAlphaTest(uint64_t *result)

{

    *result += 8;

    return result;

}



int64 GetInputType(void)

{

    return 0LL;

}



int(*CAnimBlendNode__FindKeyFrame)(int, float, int, int);

int CAnimBlendNode__FindKeyFrame_hook(int a1, float a2, int a3, int a4)

{

    if (*(uintptr_t*)(a1 + 16))

    {

        return CAnimBlendNode__FindKeyFrame(a1, a2, a3, a4);

    }

    else return 0;

}



RwFrame* CClumpModelInfo_GetFrameFromId_Post(RwFrame* pFrameResult, RpClump* pClump, int id)

{

    if (pFrameResult)

        return pFrameResult;



    uintptr_t calledFrom = 0;

    __asm__ volatile ("mov %0, lr" : "=r" (calledFrom));

    calledFrom -= g_libGTASA;



    if (calledFrom == 0x00515708                // CVehicle::SetWindowOpenFlag

        || calledFrom == 0x00515730             // CVehicle::ClearWindowOpenFlag

        || calledFrom == 0x00338698             // CVehicleModelInfo::GetOriginalCompPosition

        || calledFrom == 0x00338B2C)            // CVehicleModelInfo::CreateInstance

        return nullptr;



    for (uint i = 2; i < 40; i++)

    {

        RwFrame* pNewFrameResult = nullptr;

        uint     uiNewId = id + (i / 2) * ((i & 1) ? -1 : 1);



        pNewFrameResult = ((RwFrame * (*)(RpClump * pClump, int id))(g_libGTASA + (VER_2_1 ? 0x003856D0 : 0x00335CC0) + 1))(pClump, i);



        if (pNewFrameResult)

        {

            return pNewFrameResult;

        }

    }



    return nullptr;

}

RwFrame* (*CClumpModelInfo_GetFrameFromId)(RpClump*, int);

RwFrame* CClumpModelInfo_GetFrameFromId_hook(RpClump* a1, int a2)

{

    return CClumpModelInfo_GetFrameFromId_Post(CClumpModelInfo_GetFrameFromId(a1, a2), a1, a2);

}



void (*FxEmitterBP_c__Render)(uintptr_t* a1, int a2, int a3, float a4, char a5);

void FxEmitterBP_c__Render_hook(uintptr_t* a1, int a2, int a3, float a4, char a5)

{

    if(!a1 || !a2) return;

    uintptr_t* temp = *((uintptr_t**)a1 + 3);

    if (!temp)

    {

        return;

    }

    FxEmitterBP_c__Render(a1, a2, a3, a4, a5);

}



bool (*RwResourcesFreeResEntry)(void* entry);

bool RwResourcesFreeResEntry_hook(void* entry)

{

    bool result;

    if (entry) result = RwResourcesFreeResEntry(entry);

    else result = false;

    return result;

}



static uint32_t dwRLEDecompressSourceSize = 0;



size_t (*OS_FileRead)(OSFile a1, void *buffer, size_t numBytes);

size_t OS_FileRead_hook(OSFile a1, void *buffer, size_t numBytes)

{

    dwRLEDecompressSourceSize = numBytes;



    return OS_FileRead(a1, buffer, numBytes);

}



uint8_t* (*RLEDecompress)(uint8_t* pDest, size_t uiDestSize, uint8_t const* pSrc, size_t uiSegSize, uint32_t uiEscape);

uint8_t* RLEDecompress_hook(uint8_t* pDest, size_t uiDestSize, const uint8_t* pSrc, size_t uiSegSize, uint32_t uiEscape) {

    if (!pDest) return pDest;

    if (!pSrc) return pDest;



    if (dwRLEDecompressSourceSize == 0) {

        if (RLEDecompress) return RLEDecompress(pDest, uiDestSize, pSrc, uiSegSize, uiEscape);

        return pDest;

    }



    uint8_t* pTempDest = pDest;

    const uint8_t* pTempSrc = pSrc;

    uint8_t* pEndOfDest = &pDest[uiDestSize];

    auto* pEndOfSrc = (uint8_t*)&pSrc[dwRLEDecompressSourceSize];



    if (pDest < pEndOfDest) {

        do {

            if (*pTempSrc == uiEscape) {

                uint8_t ucCurSeg = pTempSrc[1];

                if (ucCurSeg) {

                    uint8_t* ucCurDest = pTempDest;

                    uint8_t ucCount = 0;

                    do {

                        ++ucCount;

                        if (ucCurDest + uiSegSize <= pEndOfDest && pTempSrc + 2 + uiSegSize <= pEndOfSrc) {

                            memcpy(ucCurDest, pTempSrc + 2, uiSegSize);

                        }

                        ucCurDest += uiSegSize;

                    } while (ucCurSeg != ucCount && ucCurDest < pEndOfDest);



                    pTempDest += uiSegSize * ucCurSeg;

                }

                pTempSrc += 2 + uiSegSize;

            } else {

                if (pTempSrc + uiSegSize > pEndOfSrc || pTempDest + uiSegSize > pEndOfDest)

                    break;

                memcpy(pTempDest, pTempSrc, uiSegSize);

                pTempDest += uiSegSize;

                pTempSrc += uiSegSize;

            }

        } while (pEndOfDest > pTempDest && pTempSrc < pEndOfSrc);

    }



    dwRLEDecompressSourceSize = 0;

    return pDest;

}





float (*CDraw__SetFOV)(float thiz, float a2);

float CDraw__SetFOV_hook(float thiz, float a2)

{

    float tmp = (float)((float)((float)(*(float *)&*(float *)(g_libGTASA + (VER_x32 ? 0x00A26A90 : 0xCC7F00)) - 1.3333) * 11.0) / 0.44444) + thiz;

    if(tmp > 100) tmp = 100.0;

    *(float *)(g_libGTASA + (VER_x32 ? 0x006B1CB8 : 0x88E6BC)) = tmp;

    return thiz;

}



void(*CStreaming__Init2)();

void CStreaming__Init2_hook()

{

    CStreaming__Init2();

    CStreaming::ms_memoryAvailable = 256 * 1024 * 1024;



    //*(uint32_t*)(g_libGTASA+(VER_x32 ? 0x00685FA0:0x85EBD8)) = 268435456;

    // try this

    //*(uint32_t*)(g_libGTASA+(VER_x32 ? 0x0046BE88:0x55774C)) = 268435456;

}





bool(*CPools_Load)();

bool CPools_Load_hook()

{

    int numPeds = CPools::ms_pPedPool ? CPools::ms_pPedPool->GetSize() : 0;

    int numVehicles = CPools::ms_pVehiclePool ? CPools::ms_pVehiclePool->GetSize() : 0;



    FLog("Peds: %d, Vehicles: %d", numPeds, numVehicles);



    if(numPeds > 299 && numVehicles > 611)

        FLog("large pools detected");



    return CPools_Load();

}



int(*mpg123_param)(void* mh, int key, long val, int ZERO, double fval);

int mpg123_param_hook(void* mh, int key, long val, int ZERO, double fval)

{

    // 0x2000 = MPG123_SKIP_ID3V2

    // 0x200  = MPG123_FUZZY

    // 0x100  = MPG123_SEEKBUFFER

    // 0x40   = MPG123_GAPLESS

    return mpg123_param(mh, key, val | (0x2000 | 0x200 | 0x100 | 0x40), ZERO, fval);

}



#include "Widgets/TouchInterface.h"

#include "game/Mobile/MobileSettings/MobileSettings.h"

void InjectHooks()

{

    FLog("InjectHooks");

    CHook::Write(g_libGTASA + (VER_x32 ? 0x678954 : 0x84F2D0), &Scene);



#if !VER_x32

    CHook::RET("_ZN11CPlayerInfo14LoadPlayerSkinEv");

    CHook::RET("_ZN11CPopulation10InitialiseEv");

#endif

    CCustomCarEnvMapPipeline::InjectHooks();

    CCamera::InjectHooks(); //

    CReferences::InjectHooks(); //

    CModelInfo::injectHooks(); //

    CTimer::InjectHooks(); //

    //cTransmission::InjectHooks(); //

    CAnimBlendAssociation::InjectHooks(); //

    //cHandlingDataMgr::InjectHooks(); //

    CPools::InjectHooks(); //

   // CHook::InlineHook("_ZN6CPools4LoadEv", CPools_Load, CPools_Load_hook);

    CVehicleGTA::InjectHooks(); //

    CMatrixLink::InjectHooks(); //

    CMatrixLinkList::InjectHooks(); //

    //CHook::InlineHook("_ZN10CStreaming5Init2Ev", &CStreaming__Init2_hook, &CStreaming__Init2);

    CStreaming::InjectHooks();

    CPlaceable::InjectHooks(); //

    CMatrix::InjectHooks(); //

    CCollision::InjectHooks(); //

    //CIdleCam::InjectHooks(); //

    CTouchInterface::InjectHooks(); //

    CWidgetGta::InjectHooks();

    CEntityGTA::InjectHooks(); //

    CPhysical::InjectHooks(); //

    CAnimManager::InjectHooks(); //

    //CCarEnterExit::InjectHooks();

    CPlayerPedGta::InjectHooks(); //

    CTaskManager::InjectHooks(); //

    //CPedIntelligence::InjectHooks(); //

    CWorld::InjectHooks(); //

    CGame::InjectHooks();

    ES2VertexBuffer::InjectHooks();

    CRQ_Commands::InjectHooks();

    CTxdStore::InjectHooks();

    CVisibilityPlugins::InjectHooks();

    //CAdjustableHUD::InjectHooks();

    // new

    //CClouds::InjectHooks();

    //CWeather::InjectHooks();

    //RenderBuffer::InjectHooks();

    CTimeCycle::InjectHooks();

    CCoronas::InjectHooks();

    //CDraw::InjectHooks();

    //CClock::InjectHooks();

    //CBirds::Init();

    CVehicleModelInfo::InjectHooks();

    //CPathFind::InjectHooks();

    CSprite2d::InjectHooks();

    //CFileLoader::InjectHooks();

    //CShadows::InjectHooks();

    CPickups::InjectHooks();

    CRenderer::InjectHooks();

    CStreamingInfo::InjectHooks();

    TextureDatabase::InjectHooks();

    TextureDatabaseEntry::InjectHooks();

    TextureDatabaseRuntime::InjectHooks();

    CCustomBuildingDNPipeline::InjectHooks();



    CMobileMenu::InjectHooks();

    CMobileSettings::InjectHooks();



    CHook::Write(g_libGTASA+(VER_x32 ? 0xA41140 : 0xCE3EE8), &COcclusion::aOccluders);

    CHook::Write(g_libGTASA+(VER_x32 ? 0xA45790:0xCE8538), &COcclusion::NumOccludersOnMap);

}



uintptr_t (*GetMeshPriority)(uintptr_t);

uintptr_t GetMeshPriority_hook(uintptr_t rpMesh)

{

    if (rpMesh)

    {

        RpMaterial *rpMeshMat = *(RpMaterial **)(rpMesh + (VER_x32 ? 8 : 16));

        if (rpMeshMat && (uintptr_t)rpMeshMat >= 0x1000)

        {

            if (rpMeshMat->texture && (uintptr_t)rpMeshMat->texture >= 0x1000)

            {

                if (!rpMeshMat->texture->raster || (uintptr_t)rpMeshMat->texture->raster < 0x1000)

                    return 0;

            }

        }

    }

    return GetMeshPriority(rpMesh);

}



// _ZN18CVisibilityPlugins19InitAlphaEntityListEv



void (*CRenderer__ScanWorld)(CRenderer* self);



void CRenderer__ScanWorld_hook(CRenderer* self)

{

    volatile uint16_t* ms_nCurrentScanCode = reinterpret_cast<volatile uint16_t*>(g_libGTASA + (VER_x32 ? 0x0098960C + 1 : 0x00C18350));



    if (*ms_nCurrentScanCode == 0xFFFF) {

        FLog("ScanWorld: ms_nCurrentScanCode == 0xFFFF");

        *ms_nCurrentScanCode = 0;

    }



    CRenderer__ScanWorld(self);

}



// void InstallHooks(); // Forward declaration removed







void InstallSpecialHooks()

{

    InjectHooks();

    // InstallHooks(); // Dictionary removed to fix black screen



    CHook::InstallPLT(g_libGTASA + (VER_x32 ? 0x6701D4 : 0x840708), &RLEDecompress_hook, &RLEDecompress);



    CHook::Redirect("_ZN5CGame20InitialiseRenderWareEv", &CGame::InitialiseRenderWare);

    CHook::InstallPLT(g_libGTASA + (VER_x32 ? 0x6785FC : 0x84EC20), &StartGameScreen__OnNewGameCheck_hook, &StartGameScreen__OnNewGameCheck);



    CHook::InlineHook("_Z10NvUtilInitv", &NvUtilInit_hook, &NvUtilInit);



    CHook::RET("_ZN12CCutsceneMgr16LoadCutsceneDataEPKc"); // LoadCutsceneData

    CHook::RET("_ZN12CCutsceneMgr10InitialiseEv");			// CCutsceneMgr::Initialise



    CHook::Redirect("_Z7NvFOpenPKcS0_bb", &NvFOpen);



    CHook::InlineHook("_ZN14MainMenuScreen6UpdateEf", &MainMenuScreen__Update_hook, &MainMenuScreen__Update);



    CHook::InlineHook("_ZN10CStreaming5Init2Ev", &CStreaming__Init2_hook, &CStreaming__Init2);



    CHook::RET("_ZN4CPed31RemoveWeaponWhenEnteringVehicleEi"); // CPed::RemoveWeaponWhenEnteringVehicle

    CHook::InlineHook("_Z11OS_FileReadPvS_i", &OS_FileRead_hook, &OS_FileRead);

    CHook::InlineHook("_Z32_rxOpenGLDefaultAllInOneRenderCBP10RwResEntryPvhj", &rxOpenGLDefaultAllInOneRenderCB_hook, &rxOpenGLDefaultAllInOneRenderCB);

    if (!Diag_IsNoHookPipelines()) {

        CHook::InlineHook("_ZN25CCustomBuildingDNPipeline18CustomPipeRenderCBEP10RwResEntryPvhj", &CCustomBuildingDNPipeline__CustomPipeRenderCB_hook, &CCustomBuildingDNPipeline__CustomPipeRenderCB);

        CHook::InlineHook("_ZN23CCustomBuildingPipeline18CustomPipeRenderCBEP10RwResEntryPvhj", &CCustomBuildingPipeline__CustomPipeRenderCB_hook, &CCustomBuildingPipeline__CustomPipeRenderCB);

        CHook::InlineHook("_ZN24CCustomCarEnvMapPipeline18CustomPipeRenderCBEP10RwResEntryPvhj", &CCustomCarEnvMapPipeline__CustomPipeRenderCB_hook, &CCustomCarEnvMapPipeline__CustomPipeRenderCB);

    } else {

        LOGI("[HOOK] Pipelines hooks skipped by bisect switch nohook_pipelines");

    }



    CHook::InlineHook("_Z17RpMaterialDestroyP10RpMaterial", &RpMaterialDestroy_hook, &_Z17RpMaterialDestroyP10RpMaterial);



    CHook::InlineHook("_Z15GetMeshPriorityPK6RpMesh", GetMeshPriority_hook, &GetMeshPriority);

    CHook::InlineHook("_ZN4CPed14GetWeaponSkillE11eWeaponType", &CPed__GetWeaponSkill_hook, &CPed__GetWeaponSkill);

    

    // --- WEAPON & BULLET SYNC HOOKS (Installed exactly once) ---

    if (!Diag_IsNoWeaponHooks()) {

        LOGI("[HOOK] Installing Weapon & Bullet Sync hooks...");

        

        // FireInstantHit

        CHook::InlineHook("_ZN7CWeapon14FireInstantHitEP7CEntityP7CVectorS3_S1_S3_S3_bb",

                          &CWeapon__FireInstantHit_hook, &CWeapon__FireInstantHit);

                          

        // FireSniper

        CHook::InlineHook("_ZN7CWeapon10FireSniperEP4CPedP7CEntityP7CVector", &CWeapon__FireSniper_hook,

                          &CWeapon__FireSniper);

                          

        // ProcessLineOfSight (World)

        CHook::InlineHook("_ZN6CWorld18ProcessLineOfSightERK7CVectorS2_R9CColPointRP7CEntitybbbbbbbb",

                          &CWorld__ProcessLineOfSight_hook, &CWorld__ProcessLineOfSight);

                          

        // ComputeDamageResponse

        CHook::InlineHook("_ZN28CPedDamageResponseCalculator21ComputeDamageResponseEP4CPedR18CPedDamageResponseb",

                 &CPedDamageResponseCalculator__ComputeDamageResponse_hook,

                 &CPedDamageResponseCalculator__ComputeDamageResponse);

                 

        // ProcessLineOfSight (Weapon)

        CHook::InlineHook("_ZN7CWeapon18ProcessLineOfSightERK7CVectorS2_R9CColPointRP7CEntity11eWeaponTypeS6_bbbbbbb",

                &CWeapon__ProcessLineOfSight_hook, &CWeapon__ProcessLineOfSight);

                

        // AddBullet

        CHook::InlineHook("_ZN11CBulletInfo9AddBulletEP7CEntity11eWeaponType7CVectorS3_",

                          &CBulletInfo_AddBullet_hook, &CBulletInfo_AddBullet);



        // Collision ProcessVerticalLine

        CHook::InlineHook("_ZN10CCollision19ProcessVerticalLineERK8CColLineRK7CMatrixR9CColModelR9CColPointRfbbP15CStoredCollPoly",

                &CCollision__ProcessVerticalLine_hook, &CCollision__ProcessVerticalLine);



        // CTaskSimpleUseGun

        CHook::InlineHook("_ZN17CTaskSimpleUseGun17RemoveStanceAnimsEP4CPedf",

                          &CTaskSimpleUseGun__RemoveStanceAnims_hook,

                          &CTaskSimpleUseGun__RemoveStanceAnims);

        CHook::InlineHook("_ZN17CTaskSimpleUseGun9StartAnimEP4CPed",

                          &CTaskSimpleUseGun__StartAnim_hook,

                          &CTaskSimpleUseGun__StartAnim);

        CHook::InlineHook("_ZN12CAnimManager14BlendAnimationEP7RpClump12AssocGroupId11AnimationIdf",

                          &CAnimManager__BlendAnimation2_hook,

                          &CAnimManager__BlendAnimation2);

        CHook::InlineHook("_ZN21CAnimBlendAssociation17SetFinishCallbackEPFvPS_PvES1_",

                          &CAnimBlendAssociation__SetFinishCallback_hook,

                          &CAnimBlendAssociation__SetFinishCallback);

                          

        LOGI("[HOOK] Weapon & Bullet Sync hooks installed");

    } else {

        LOGI("[HOOK] Weapon & bullet sync hooks skipped by bisect switch no_weapon_hooks");

    }



    // CWorld::ProcessPedsAfterPreRender (Moved from CWorld::InjectHooks)

    CHook::InstallPLT(g_libGTASA + (VER_x32 ? 0x675C58 : 0x849A20), &CWorld::ProcessPedsAfterPreRender);

}



/*signed int (*OS_FileOpen)(unsigned int a1, int* a2, const char* a3, int a4);



signed int OS_FileOpen_hook(unsigned int a1, int* a2, const char* a3, int a4)

{

    uintptr_t calledFrom = 0;



#ifdef __aarch64__

    __asm__ volatile("mov %0, x30" : "=r"(calledFrom));

#else

    __asm__ volatile("mov %0, lr" : "=r"(calledFrom));

#endif



    calledFrom -= g_libGTASA;



    signed int retn = OS_FileOpen(a1, a2, a3, a4);



    if (

#ifdef __aarch64__

calledFrom == 0x00284278

#else

        calledFrom == 0x001E8124 + 1

#endif

            )

    {

        if (isEncrypted(a3))

        {

            lastOpenedFile = *a2;

        }

    }



    return retn;

}*/









#include <EGL/egl.h>

#include <GLES2/gl2.h>   // If using OpenGL ES 2.0 or 3.0



void InstallHooks() {

    CHook::Redirect("_Z13Render2dStuffv", &Render2dStuff);

    CHook::Redirect("_Z13RenderEffectsv", &RenderEffects);

    CHook::InlineHook("_Z14AND_TouchEventiiii", &AND_TouchEvent_hook, &AND_TouchEvent);



    CHook::Redirect("_ZN11CHudColours12GetIntColourEh", &CHudColours__GetIntColour); // dangerous

    CHook::Redirect("_ZN6CRadar19GetRadarTraceColourEjhh",

                    &CRadar__GetRadarTraceColor); // dangerous

    CHook::InlineHook("_ZN6CRadar12SetCoordBlipE9eBlipType7CVectorj12eBlipDisplayPc",

                      &CRadar__SetCoordBlip_hook, &CRadar__SetCoordBlip);

    CHook::InlineHook("_ZN6CRadar20DrawRadarGangOverlayEb", &CRadar_DrawRadarGangOverlay_hook,

                      &CRadar_DrawRadarGangOverlay);



    CHook::Redirect("_Z10GetTexturePKc", &CUtil::GetTexture);



    CHook::InlineHook("_ZN14MainMenuScreen6OnExitEv", &MainMenuScreen__OnExit_hook,

                      &MainMenuScreen__OnExit);



    // Note: CTaskSimpleUseGun, CWeapon and CCollision hooks are installed once in InstallSpecialHooks()



    CHook::InlineHook("_ZN6CRadar9ClearBlipEi", &CRadar_ClearBlip_hook, &CRadar_ClearBlip);



    CHook::InlineHook("_ZN19CUpsideDownCarCheck15IsCarUpsideDownEPK8CVehicle",

                      &CUpsideDownCarCheck__IsCarUpsideDown_hook,

                      &CUpsideDownCarCheck__IsCarUpsideDown);



    CHook::InlineHook("_ZN16CTaskSimpleGetUp10ProcessPedEP4CPed",

                      &CTaskSimpleGetUp__ProcessPed_hook,

                      &CTaskSimpleGetUp__ProcessPed); // CTaskSimpleGetUp::ProcessPed

    CHook::InlineHook("_ZN7CObject6RenderEv", &CObject_Render_hook, &CObject_Render);



    CHook::Redirect("_Z19PlayerIsEnteringCarv", &PlayerIsEnteringCar);

    if (*(uint8_t *) (g_libGTASA + (VER_x32 ? 0x6B8B9C : 0x896135))) {

        CHook::Redirect("_ZNK14TextureListing11GetMipCountEv", &getmip);

    }



    if (!eglGetProcAddress("glAlphaFuncQCOM")) {

        // If "glAlphaFuncQCOM" is not available, try "glAlphaFunc"



        if (eglGetProcAddress("glAlphaFunc")) {

            // If "glAlphaFunc" is found, store the address in the global library

            *((void **) (g_libGTASA +

                         (VER_x32 ? 0x6BCBF8 : 0x89A1B0))) = (void *) eglGetProcAddress(

                    "glAlphaFunc");

        } else {

            // If neither function is available, hook the fallback symbol

            CHook::Redirect("_Z25RQ_Command_rqSetAlphaTestRPc", &RQCommand_rqSetAlphaTest);

        }

    }



    CHook::Redirect("_ZN4CHID12GetInputTypeEv", &GetInputType);



#if VER_x32

    CHook::InlineHook("_ZN14CAnimBlendNode12FindKeyFrameEf", &CAnimBlendNode__FindKeyFrame_hook, &CAnimBlendNode__FindKeyFrame);

    CHook::InlineHook("_ZN15CClumpModelInfo14GetFrameFromIdEP7RpClumpi", &CClumpModelInfo_GetFrameFromId_hook, &CClumpModelInfo_GetFrameFromId);

#endif



    CHook::InlineHook("_ZN13FxEmitterBP_c6RenderEP8RwCamerajfh", &FxEmitterBP_c__Render_hook,

                      &FxEmitterBP_c__Render);

    CHook::InlineHook("_Z23RwResourcesFreeResEntryP10RwResEntry", &RwResourcesFreeResEntry_hook,

                      &RwResourcesFreeResEntry);



    ms_fAspectRatio = (float *) (g_libGTASA + (VER_x32 ? 0xA26A90 : 0xCC7F00));

    CHook::InlineHook("_ZN4CHud14DrawCrossHairsEv", &DrawCrosshair_hook, &DrawCrosshair);



    // retexture

    CHook::InlineHook("_ZN7CEntity6RenderEv", &CEntity_Render_hook, &CEntity_Render);



#if VER_x32

    CHook::UnFuck(g_libGTASA + 0x4DD9E8);

    *(float*)(g_libGTASA + 0x4DD9E8) = 0.015f;

#else

    CHook::Write(g_libGTASA + 0x5DF790, 0x90000AA9);

    CHook::Write(g_libGTASA + 0x5DF794, 0xBD48D521);

#endif



    CHook::InlineHook("_ZN5CDraw6SetFOVEfb", &CDraw__SetFOV_hook, &CDraw__SetFOV);



    CHook::InlineHook("mpg123_param", &mpg123_param_hook, &mpg123_param);



    CHook::InlineHook("_ZN4CPad27CycleCameraModeDownJustDownEv",

                      CPad__CycleCameraModeDownJustDown_hook, &CPad__CycleCameraModeDownJustDown);



    CHook::InlineHook("_ZN4CCam7ProcessEv", CCam__Process_hook, &CCam__Process);



#if VER_x32

    CHook::NOP(g_libGTASA + 0x002A4A62, 2); // Game - SocialClub

#else

    CHook::NOP(g_libGTASA + 0x003634A4, 1); // Game - SocialClub

#endif

    //CHook::InlineHook("_ZN6CRadar9ClearBlipEi", CRadar__ClearBlip_hook, &CRadar__ClearBlip);

    CHook::InlineHook("_ZN6CRadar13DrawRadarMaskEv", &DrawRadarMask_hook, &DrawRadarMask);

    CHook::InlineHook("_ZN6CRadar15LimitRadarPointER9CVector2D", &CRadar__LimitRadarPoint_hook, &CRadar__LimitRadarPoint);

    CHook::InlineHook("_ZN6CRadar15DrawRadarSpriteEtffh", (uintptr_t) CRadar__DrawRadarSprite_hook,

                      (uintptr_t *) &CRadar__DrawRadarSprite);





    //CHook::InlineHook("_Z16_rxPacketDestroyP8RxPacket", rxPacketDestroy_hook, rxPacketDestroy);



    //CHook::InlineHook("_ZN18CVisibilityPlugins19InitAlphaEntityListEv", CVisibilityPlugins__InitAlphaEntityList_hook, CVisibilityPlugins__InitAlphaEntityList);



    //CHook::InlineHook("_ZN9CRenderer9ScanWorldEv", CRenderer__ScanWorld_hook, CRenderer__ScanWorld);



    CHook::InlineHook("_ZN16cHandlingDataMgr13FindExactWordEPcS0_ii", &cHandlingDataMgr__FindExactWord_hook, &cHandlingDataMgr__FindExactWord);

	//CHook::Redirect("_ZN16cHandlingDataMgr22ConvertDataToGameUnitsEP13tHandlingData", &cHandlingDataMgr__ConvertDataToGameUnits);

    HookCPad();

}

