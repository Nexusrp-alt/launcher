#include "../main.h"



#include "../game/game.h"



#include "../net/netgame.h"



#include "gui.h"



#include "../playertags.h"



#include "../net/playerbubblepool.h"



#include "vendor/str_obfuscator/str_obfuscator.hpp"



#include "../game/Mobile/MobileMenu/MobileMenu.h"



// voice



#include "../voice_new/Plugin.h"



#include "../voice_new/MicroIcon.h"



#include "../voice_new/SpeakerList.h"



#include "../voice_new/Network.h"







#include "../gui/samp_widgets/voicebutton.h"



#include "game/Textures/TextureDatabaseRuntime.h"



#include "game/Streaming.h"



#include "game/Pools.h"



#include "game/CGPS.hpp"







#include "../java/jniutil.h"



#include "../game/pad.h"



#include "../net/localplayer.h"







extern GPS* pGPS;



extern CNetGame* pNetGame;



extern CPlayerTags* pPlayerTags;



extern CJavaWrapper* pJavaWrapper;



extern UI* pUI;



extern CMobileMenu* CMobileMenu;



extern CSettings* pSettings;



extern CGame* pGame;



extern "C" bool IsClassicHudMode();
// Dialogo Java (login/menus) aberto: definido em java/jniutil.cpp.
extern bool g_bNexusJavaDialogVisible;







static bool bAFKInitialized = false;







UI::UI(const ImVec2& display_size, const std::string& font_path)



        : Widget(), ImGuiWrapper(display_size, font_path), m_pJavaWrapper(nullptr)



{



    UISettings::Initialize(display_size);



    this->setFixedSize(display_size);







    // Загружаем сохраненное состояние FPS info



    if(pSettings) {



        m_bShowFPSInfo = pSettings->GetFPSInfo();



    }



}







bool UI::initialize()



{



    if (!ImGuiWrapper::initialize()) return false;







    m_splashScreen = new SplashScreen();



    this->addChild(m_splashScreen);



    m_splashScreen->setFixedSize(size());



    m_splashScreen->setPosition(ImVec2(0.0f, 0.0f));



    m_splashScreen->setVisible(true);







    m_chat = new Chat();



    this->addChild(m_chat);



    m_chat->setFixedSize(UISettings::chatSize());



    m_chat->setPosition(UISettings::chatPos());



    m_chat->setItemSize(UISettings::chatItemSize());



    m_chat->setVisible(false);







    m_buttonPanel = new ButtonPanel();



    this->addChild(m_buttonPanel);



    m_buttonPanel->setFixedSize(UISettings::buttonPanelSize());



    m_buttonPanel->setPosition(UISettings::buttonPanelPos());



    m_buttonPanel->setVisible(false);







    m_voiceButton = new VoiceButton();



    this->addChild(m_voiceButton);



    m_voiceButton->setFixedSize(UISettings::buttonVoiceSize());



    m_voiceButton->setPosition(UISettings::buttonVoicePos());



    m_voiceButton->setVisible(false);







    m_spawn = new Spawn();



    this->addChild(m_spawn);



    m_spawn->setFixedSize(UISettings::spawnSize());



    m_spawn->setPosition(UISettings::spawnPos());



    m_spawn->setVisible(false);







    m_dialog = new Dialog();



    this->addChild(m_dialog);



    m_dialog->setVisible(false);



    m_dialog->setMinSize(UISettings::dialogMinSize());



    m_dialog->setMaxSize(UISettings::dialogMaxSize());







    m_keyboard = new Keyboard();



    this->addChild(m_keyboard);



    m_keyboard->setFixedSize(UISettings::keyboardSize());



    m_keyboard->setPosition(UISettings::keyboardPos());



    m_keyboard->setVisible(false);







    m_playerTabList = new PlayerTabList();



    //this->addChild(m_playerTabList);







    label = new Label(" ", ImColor(1.0f, 1.0f, 1.0f), true, UISettings::fontSize() / 2);



    pUI->addChild(label);







    label2 = new Label(" ", ImColor(1.0f, 1.0f, 1.0f), true, UISettings::fontSize() / 2);



    pUI->addChild(label2);







    label3 = new Label(" ", ImColor(1.0f, 1.0f, 1.0f), true, UISettings::fontSize() / 2);



    pUI->addChild(label3);







    label4 = new Label(" ", ImColor(1.0f, 1.0f, 1.0f), true, UISettings::fontSize() / 2);



    pUI->addChild(label4);







/*



    Label* d_label1;



    if(VER_x32)



    {



        d_label1 = new Label(cryptor::create("2.10 SA-MP (armeabi-v7a)").decrypt(), ImColor(1.0f, 1.0f, 1.0f), true, UISettings::fontSize() / 2.5);



        this->addChild(d_label1);



        d_label1->setPosition(ImVec2(3.0, 3.0));



    }



    else



    {



        d_label1 = new Label(cryptor::create("2.10 SA-MP (arm64-v8a)").decrypt(), ImColor(1.0f, 1.0f, 1.0f), true, UISettings::fontSize() / 2.5);



        this->addChild(d_label1);



        d_label1->setPosition(ImVec2(3.0, 3.0));



    }



*/







    return true;



}







#include "../game/CGPS.hpp"



#include "../game/pad.h"



void UI::render()



{



    ImGuiWrapper::render();







    if(m_bShowFPSInfo) {



        renderDebug();



    } else {



        if(label) label->setText(" ");



        if(label2) label2->setText(" ");



        if(label3) label3->setText(" ");



        if(label4) label4->setText(" ");



    }















    ProcessPushedTextdraws();







    if (m_bNeedClearMousePos) {



        ImGuiIO& io = ImGui::GetIO();



        io.MousePos = ImVec2(-1, -1);



        m_bNeedClearMousePos = false;



    }







    if (m_playerTabList && m_playerTabList->visible())



        m_playerTabList->Tick();



}







void UI::ToggleFPSInfo()



{



    m_bShowFPSInfo = !m_bShowFPSInfo;







    // Сохраняем настройку



    if(pSettings) {



        pSettings->SetFPSInfo(m_bShowFPSInfo);



    }



}







void UI::shutdown()



{



    ImGuiWrapper::shutdown();



}







void UI::drawList()



{



    if (!visible()) return;







    if (pPlayerTags) pPlayerTags->Render(renderer());



    if (pNetGame && pNetGame->GetTextLabelPool()) pNetGame->GetTextLabelPool()->Render(renderer());



    if (pNetGame && pNetGame->GetPlayerBubblePool()) pNetGame->GetPlayerBubblePool()->Render(renderer());







    if (pGPS) pGPS->DoPathDraw();







    draw(renderer());



}







void UI::touchEvent(const ImVec2& pos, TouchType type) { touchEvent(pos, type, -1); }

void UI::touchEvent(const ImVec2& pos, TouchType type, int pointerId)



{



    if(!visible()) return;

    // v1.23 auditoria: dialogo Java (login/menus) ou TAB abertos --
    // nenhum toque chega ao chat/spawn atras deles. Antes tocar no
    // login sobre a area do chat abria o teclado atras do dialogo
    // (o bloqueio nos hooks roda DEPOIS deste touchEvent).
    if (g_bNexusJavaDialogVisible) return;
    if (m_playerTabList && m_playerTabList->visible()) return;







    if (m_keyboard->visible() && m_keyboard->contains(pos))



    {



        m_keyboard->touchEvent(pos, type);



        return;



    }







    if (m_dialog->visible() && m_dialog->contains(pos))



    {



        m_dialog->touchEvent(pos, type);



        return;



    }







    if (m_chat && m_chat->isVisible() && (m_chat->contains(pos) || m_chat->isInteracting()))



    {



        m_chat->touchEvent(pos, type, pointerId);



        return;



    }







    Widget::touchEvent(pos, type);



}







enum eTouchType



{



    TOUCH_POP = 1,



    TOUCH_PUSH = 2,



    TOUCH_MOVE = 3



};







static ImVec4 s_keysWindowRect = ImVec4(0.0f, 0.0f, 0.0f, 0.0f);







bool UI::isKeysWindowHovered(const ImVec2& pos)
{
    if (!visible()) return false;
    // v1.18 (bug raiz): aqui havia "if (!IsClassicHudMode()) return false",
    // ou seja, no HUD Nexus (o padrao) a fileira >>/Alt/MENU/CONFIG/CELULAR
    // nunca era reconhecida como tocada: o toque vazava para o GTA (camera
    // girava junto) e, com outro dedo no joystick/camera, o botao nem
    // registrava -- era o "botao nao funciona" do teste. A fileira existe
    // nos dois modos, entao o reconhecimento vale nos dois. Area de toque
    // acolchoada 14px alem do desenho em cada lado (dedo > pixel).
    if (s_keysWindowRect.z <= s_keysWindowRect.x) return false;
    const float pad = 14.0f;
    return (pos.x >= s_keysWindowRect.x - pad && pos.x <= s_keysWindowRect.z + pad &&
            pos.y >= s_keysWindowRect.y - pad && pos.y <= s_keysWindowRect.w + pad);
}







static int s_iActiveImGuiPointer = -1;







bool UI::OnTouchEvent(int type, int num, int x, int y)



{



    ImGuiIO& io = ImGui::GetIO();







    switch (type)



    {



        case TOUCH_PUSH:



        {



            bool isKeysHit = isKeysWindowHovered(ImVec2(x, y));
            // v1.18: so o toque NA fileira vira mouse do ImGui. Antes
            // qualquer primeiro dedo (joystick/camera) tomava o ponteiro
            // e o segundo dedo em CONFIG/CELULAR era ignorado.
            if (isKeysHit && s_iActiveImGuiPointer == -1)



            {



                s_iActiveImGuiPointer = num;



                io.MousePos = ImVec2(x, y);



                io.MouseDown[0] = true;



            }



            break;



        }







        case TOUCH_POP:



        {



            if (s_iActiveImGuiPointer == num)



            {



                s_iActiveImGuiPointer = -1;



                io.MouseDown[0] = false;



                m_bNeedClearMousePos = true;



            }



            break;



        }







        case TOUCH_MOVE:



        {



            if (s_iActiveImGuiPointer == num)



            {



                io.MousePos = ImVec2(x, y);



            }



            break;



        }



    }







    return true;



}







#include "../settings.h"



void UI::renderDebug()



{



    static bool s_labelsCleared = false;



    if (!s_labelsCleared) {



        if(label2) label2->setText(" ");



        if(label3) label3->setText(" ");



        if(label4) label4->setText(" ");



        s_labelsCleared = true;



    }







    // Throttle expensive mallinfo heap walk to once every 3 seconds



    static uint32_t s_lastMemCheck = 0;



    uint32_t nowTicks = CTimer::m_snTimeInMillisecondsNonClipped;



    if (nowTicks - s_lastMemCheck > 3000) {



        s_lastMemCheck = nowTicks;



        struct mallinfo memInfo = mallinfo();



        int totalAllocatedMB  = memInfo.uordblks / (1024 * 1024);



        if (totalAllocatedMB >= 600)



        {



            CStreaming::MakeSpaceFor(500);



        }



    }







    if (!m_bShowFPSInfo || !pSettings->Get().iFPSCounter || m_chat->active() || m_keyboard->visible())



    {



        if(label) label->setText(" ");



        return;



    }







    static float fps = 60.f;



    static auto lastTick = CTimer::m_snTimeInMillisecondsNonClipped;



    if(CTimer::m_snTimeInMillisecondsNonClipped - lastTick > 500) {



        lastTick = CTimer::m_snTimeInMillisecondsNonClipped;



        fps = std::clamp(CTimer::game_FPS, 10.f, (float) 120);



    }







    char szStr[30];



    snprintf(&szStr[0], sizeof(szStr), "FPS: %.0f", fps);



    ImVec2 pos = ImVec2(pUI->ScaleX(40.0f), pUI->ScaleY(1080.0f - UISettings::fontSize() * 3.5));



    label->setText(&szStr[0]);



    label->setPosition(pos);



}







void UI::PushToBufferedQueueTextDrawPressed(uint16_t textdrawId)



{



    BUFFERED_COMMAND_TEXTDRAW* pCmd = m_BufferedCommandTextdraws.WriteLock();







    pCmd->textdrawId = textdrawId;







    m_BufferedCommandTextdraws.WriteUnlock();



}







void UI::ProcessPushedTextdraws()



{



    BUFFERED_COMMAND_TEXTDRAW* pCmd = nullptr;



    while (pCmd = m_BufferedCommandTextdraws.ReadLock())



    {



        RakNet::BitStream bs;



        bs.Write(pCmd->textdrawId);



        pNetGame->GetRakClient()->RPC(&RPC_ClickTextDraw, &bs, HIGH_PRIORITY, RELIABLE_SEQUENCED, 0, false, UNASSIGNED_NETWORK_ID, 0);



        m_BufferedCommandTextdraws.ReadUnlock();



    }



}







void UI::SetEat(float eate){



    eat = static_cast<int>(eate);



}



void UI::SetDrink(float drinke){



    drink = static_cast<int>(drinke);



}







void UI::SetBankMoney(uint32_t bank)



{



    bankMoney = bank;



    FLog("SetBankMoney: %u", bankMoney);



}







int UI::GetEat(){



    return eat;



}







int UI::GetDrink(){



    return drink;



}



int UI::GetBankMoney() {



    return bankMoney;



}







void UI::SetFuel(float fuel) {



    m_fuel = static_cast<uint8_t>(fuel);



}







void UI::ShowSpeed(){



    if (!pJavaWrapper) return;



    static bool s_speedAlreadyHidden = false;



    if (s_speedAlreadyHidden) return;



    s_speedAlreadyHidden = true;







    if (!pGame || !pNetGame || !pGame->FindPlayerPed()->IsInVehicle()) {



        pJavaWrapper->HideSpeed();



        return;



    }



    if (pGame->FindPlayerPed()->IsAPassenger()) {



        pJavaWrapper->HideSpeed();



        return;



    }



    //скрытие спидака ебучего #CRMPGOVNO



    if (gMobileMenu->pendingScreen){



        pJavaWrapper->HideSpeed();



        return;



    }







    int i_speed = 0;



    int vehicleHP = 0;



    CVehicle *pVehicle = nullptr;



    CVehiclePool *pVehiclePool = pNetGame->GetVehiclePool();



    CPlayerPed *pPlayerPed = pGame->FindPlayerPed();



    VEHICLEID id = pVehiclePool->FindIDFromGtaPtr(pPlayerPed->GetGtaVehicle());



    pVehicle = pVehiclePool->GetAt(id);







    if (pUI->m_chat->active()){



        pJavaWrapper->HideSpeed();



        return;



    }







    if(pPlayerPed)



    {



        if(pVehicle && pVehicle->m_pVehicle)



        {



            CVector vecMoveSpeed = pVehicle->m_pVehicle->GetMoveSpeed();;



            i_speed = sqrt((vecMoveSpeed.x * vecMoveSpeed.x) + (vecMoveSpeed.y * vecMoveSpeed.y) + (vecMoveSpeed.z * vecMoveSpeed.z)) * 180;



            vehicleHP = (int)(pVehicle->m_pVehicle->fHealth / 10.0f);







            // Holatlarni to'g'ridan-to'g'ri avtomobildan olamiz



            bEngine = pVehicle->m_pVehicle->m_nVehicleFlags.bEngineOn;



            bLights = pVehicle->m_pVehicle->m_nVehicleFlags.bLightsOn;



            



            // Eshiklar holati (0 - ochiq, boshqa qiymatlar - qulflangan)



            bDoor = (pVehicle->m_pVehicle->m_nDoorLock != CARLOCK_UNLOCKED && 



                     pVehicle->m_pVehicle->m_nDoorLock != CARLOCK_NOT_USED) ? 1 : 0;



        }



    }



    // Disabled launcher speedometer per user request (server has its own speedometer)



    pJavaWrapper->HideSpeed();



}



void UI::renderKeys()
{
    // v1.18: retangulo de toque zerado a cada frame antes de qualquer
    // saida -- fileira escondida (dialogo/teclado) nao deixa area
    // fantasma consumindo toque onde ela estava.
    s_keysWindowRect = ImVec4(0.0f, 0.0f, 0.0f, 0.0f);
    if (!pNetGame) return;
    if (m_dialog && m_dialog->visible()) return;
    // v1.16: a fileira some com dialogo Java (login/menus), teclado ou
    // chat aberto -- antes ela ficava clicavel ao lado do login.
    // v1.18: m_chat->active() e a flag generica de Widget (nunca ligada
    // no chat); quem sabe se esta digitando e isKeyboardActive().
    if (g_bNexusJavaDialogVisible) return;
    if (m_keyboard && m_keyboard->visible()) return;
    if (m_chat && m_chat->isKeyboardActive()) return;
    if (m_playerTabList && m_playerTabList->visible()) return;
    if (pGame && !pGame->IsToggledHUDElement(HUD_ELEMENT_BUTTONS)) return;

    ImGuiIO& io = ImGui::GetIO();
    // v1.18: altura de dedo de verdade (~8,5% da altura da tela, min
    // 46px). Antes ScaleY(50) dava 33px em 720p (minimo 38) com fonte
    // efetiva de ~34px: texto espremido/cortado e alvo menor que o dedo.
    // v1.19: fileira menor e translucida (no video eram blocos roxos
    // gigantes cobrindo 1/3 da tela). 7% da altura continua dedo.
    float btnH = io.DisplaySize.y * 0.070f;
    if (btnH < 42.0f) btnH = 42.0f;
    if (btnH > 80.0f) btnH = 80.0f;
    // v1.21: tamanho/transparencia dos botoes (configuracoes do
    // launcher). Padrao 1.0/1.0 = fileira v1.20 intacta. A fonte
    // acompanha porque e proporcional a btnH (abaixo).
    float btnScale = 1.0f;
    float btnOpacity = 1.0f;
    if (pSettings) {
        btnScale = pSettings->Get().fButtonScale;
        btnOpacity = pSettings->Get().fButtonOpacity;
    }
    if (btnScale < 0.70f) btnScale = 0.70f;
    if (btnScale > 1.30f) btnScale = 1.30f;
    if (btnOpacity < 0.30f) btnOpacity = 0.30f;
    if (btnOpacity > 1.0f) btnOpacity = 1.0f;
    btnH *= btnScale;
    float btnW = btnH * 1.30f;
    ImVec2 vecButSize = ImVec2(btnW, btnH);

    ImGui::PushStyleVar(ImGuiStyleVar_WindowPadding, ImVec2(2.0f, 2.0f));
    ImGui::PushStyleVar(ImGuiStyleVar_ItemSpacing, ImVec2(ScaleX(12.0f), ScaleY(8.0f)));
    ImGui::PushStyleVar(ImGuiStyleVar_FrameRounding, ScaleY(5.0f));
    ImGui::PushStyleVar(ImGuiStyleVar_FramePadding, ImVec2(0.0f, 0.0f));

    // Nexus identity: white text on translucent dark-violet buttons,
    // violet when pressed (was amber/grey left over from the base client).
    // v1.21: opacidade do jogador multiplica o alfa de fundo/texto
    // (o botao apertado continua bem visivel: piso de 0.85 no ativo).
    ImGui::PushStyleColor(ImGuiCol_Text, ImVec4(1.0f, 1.0f, 1.0f, btnOpacity));
    ImGui::PushStyleColor(ImGuiCol_Button, ImVec4(0.12f, 0.05f, 0.22f, 0.62f * btnOpacity));
    ImGui::PushStyleColor(ImGuiCol_ButtonHovered, ImVec4(0.29f, 0.16f, 0.42f, 0.92f * btnOpacity));
    ImGui::PushStyleColor(ImGuiCol_ButtonActive, ImVec4(0.63f, 0.0f, 1.0f, btnOpacity < 0.85f ? 0.85f : btnOpacity));
    ImGui::PushStyleColor(ImGuiCol_WindowBg, ImVec4(0.0f, 0.0f, 0.0f, 0.0f));
    ImGui::PushStyleColor(ImGuiCol_Border, ImVec4(0.0f, 0.0f, 0.0f, 0.0f));

    // Fileira sempre ABAIXO do chat (nunca sobre ele) e acima do meio
    // da tela: chat ocupa o topo-esquerda, centro livre.
    // v1.20: logo abaixo da caixa do chat (nunca sobre ela), sem o
    // minimo forcado de 30% que empurrava a fileira p/ o meio da tela
    // quando o chat era curto. Teto de 40% p/ nao cair no joystick.
    float keysPosY = UISettings::chatPos().y + UISettings::chatSize().y + ScaleY(8.0f);
    if (keysPosY < io.DisplaySize.y * 0.16f) keysPosY = io.DisplaySize.y * 0.16f;
    // v1.24: teto 40%->46%: com chat de muitas linhas a fileira
    // ficava POR CIMA das ultimas linhas do chat.
    if (keysPosY > io.DisplaySize.y * 0.46f) keysPosY = io.DisplaySize.y * 0.46f;
    float keysPosX = UISettings::chatPos().x;
    ImGui::SetNextWindowPos(ImVec2(keysPosX, keysPosY), ImGuiCond_Always);
    ImGui::Begin("###keys", nullptr,
        ImGuiWindowFlags_NoTitleBar |
        ImGuiWindowFlags_NoResize |
        ImGuiWindowFlags_NoScrollbar |
        ImGuiWindowFlags_NoSavedSettings |
        ImGuiWindowFlags_AlwaysAutoResize);
    // Fonte proporcional ao botao (texto ~42% da altura): cabe inteiro
    // em qualquer resolucao, sem cortar em cima/embaixo.
    {
        float fonteBase = UISettings::fontSize();
        float escala = (fonteBase > 1.0f) ? (btnH * 0.42f / fonteBase) : 0.80f;
        if (escala < 0.45f) escala = 0.45f;
        if (escala > 1.30f) escala = 1.30f;
        ImGui::SetWindowFontScale(escala);
    }

    // v1.16: largura MEDIDA pelo texto real da fonte em uso. Antes a
    // largura era multiplo fixo da altura (CONFIG=2,09x a altura) e a
    // fonte efetiva (~34 px em 720p) nao cabia: lia-se "CONFI"/"CELULA"
    // com o botao seguinte cobrindo o fim da palavra. Agora cada caixa
    // tem texto inteiro + respiro dos dois lados, em qualquer tela/fonte.
    auto nexusLargura = [&](const char* texto, float minimo) {
        float w = ImGui::CalcTextSize(texto).x + ScaleX(24.0f);
        return w > minimo ? w : minimo;
    };
    const float wToggle  = nexusLargura(">>", btnW * 0.85f);
    const float wF       = nexusLargura("F", btnW * 0.85f);
    const float wY       = nexusLargura("Y", btnW * 0.85f);
    const float wAlt     = nexusLargura("Alt", btnW);
    const float wMenu    = nexusLargura("MENU", btnW * 1.30f);
    const float wConfig  = nexusLargura("CONFIG", btnW * 1.55f);
    const float wCelular = nexusLargura("CELULAR", btnW * 1.85f);

    // 1. Toggle button << / >>
    static uint32_t s_lastToggleTick = 0;
    if (ImGui::Button(m_bKeysStatus ? "<<" : ">>", ImVec2(wToggle, btnH)))
    {
        uint32_t now = GetTickCount();
        if (now - s_lastToggleTick >= 300)
        {
            s_lastToggleTick = now;
            m_bKeysStatus = !m_bKeysStatus;
        }
    }

    // 2. Alt button
    ImGui::SameLine();
    static uint32_t s_lastAltTick = 0;
    if (ImGui::Button("Alt", ImVec2(wAlt, btnH)))
    {
        uint32_t now = GetTickCount();
        if (now - s_lastAltTick >= 400)
        {
            s_lastAltTick = now;
            CPlayerPool* pPlayerPool = pNetGame->GetPlayerPool();
            if (pPlayerPool && pPlayerPool->GetLocalPlayer())
            {
                CPlayerPed* pPed = pPlayerPool->GetLocalPlayer()->GetPlayerPed();
                if (pPed && !pPed->IsInVehicle() && !pPed->IsAPassenger())
                {
                    LocalPlayerKeys.bKeys[ePadKeys::KEY_WALK] = true;
                }
                else
                {
                    LocalPlayerKeys.bKeys[ePadKeys::KEY_FIRE] = true;
                }
            }
        }
    }

    // v1.19: F/Y de interacao SEMPRE visiveis na primeira fileira
    // (antes escondidos atras do >>: sem F/Y o jogador nao entra em
    // casa/loja/prefeitura -- referencia mostra F/Y sempre na tela).
    {
        static uint32_t s_lastF1Tick = 0;
        static uint32_t s_lastY1Tick = 0;
        uint32_t agora = GetTickCount();
        ImGui::SameLine();
        if (ImGui::Button("F", ImVec2(wF, btnH)))
        {
            if (agora - s_lastF1Tick >= 400)
            {
                s_lastF1Tick = agora;
                LocalPlayerKeys.bKeys[ePadKeys::KEY_SECONDARY_ATTACK] = true;
            }
        }
        ImGui::SameLine();
        if (ImGui::Button("Y", ImVec2(wY, btnH)))
        {
            if (agora - s_lastY1Tick >= 400)
            {
                s_lastY1Tick = agora;
                LocalPlayerKeys.bKeys[ePadKeys::KEY_YES] = true;
            }
        }
    }

    // Nexus MENU button: o botao de menu do HUD Java estava visibility=gone
    // no layout (morto/invisivel); o /menu agora tem botao de verdade na
    // fileira, sempre visivel, mesmo caminho do CONFIG.
    ImGui::SameLine();
    static uint32_t s_lastMenuTick = 0;
    if (ImGui::Button("MENU", ImVec2(wMenu, btnH)))
    {
        uint32_t now = GetTickCount();
        if (now - s_lastMenuTick >= 700)
        {
            s_lastMenuTick = now;
            pNetGame->SendChatCommand("/menu");
        }
    }

    // Nexus CONFIG button: always visible (outside the << / >> expandable
    // part), a bit wider because of the text. Sends /config to the server,
    // the same path the GPS button uses (CNetGame::SendChatCommand).
    // renderKeys() already returns early while a dialog is visible, so
    // this button hides together with the rest of the row.
    ImGui::SameLine();
    static uint32_t s_lastConfigTick = 0;
    if (ImGui::Button("CONFIG", ImVec2(wConfig, btnH)))
    {
        uint32_t now = GetTickCount();
        if (now - s_lastConfigTick >= 700)
        {
            s_lastConfigTick = now;
            pNetGame->SendChatCommand("/config");
        }
    }

    // Nexus CELULAR button: always visible next to CONFIG. Opens the
    // in-game phone (/celular on the server: call, SMS, bank, Uber,
    // emergency, OLX) with one tap, like the reference servers, instead
    // of forcing the player to type the command. Same SendChatCommand
    // path and debounce as CONFIG; hides with the row while a dialog
    // (including the phone itself) is visible.
    ImGui::SameLine();
    static uint32_t s_lastCelularTick = 0;
    if (ImGui::Button("CELULAR", ImVec2(wCelular, btnH)))
    {
        uint32_t now = GetTickCount();
        if (now - s_lastCelularTick >= 700)
        {
            s_lastCelularTick = now;
            pNetGame->SendChatCommand("/celular");
        }
    }

    // Jetpack button (if in jetpack mode)
    CPlayerPool* pJetpackCheckPool = pNetGame->GetPlayerPool();
    if (pJetpackCheckPool && pJetpackCheckPool->GetLocalPlayer() && pJetpackCheckPool->GetLocalPlayer()->GetPlayerPed() &&
        pJetpackCheckPool->GetLocalPlayer()->GetPlayerPed()->IsInJetpackMode())
    {
        ImGui::SameLine();
        ImGui::Button("^", vecButSize);
        LocalPlayerKeys.bKeys[ePadKeys::KEY_ACTION] = ImGui::IsItemActive();
    }

    // 3. Situational G button
    CVehiclePool* pVehiclePool = pNetGame->GetVehiclePool();
    if (pVehiclePool)
    {
        CPlayerPool* pPlayerPool = pNetGame->GetPlayerPool();
        if (pPlayerPool && pPlayerPool->GetLocalPlayer())
        {
            CPlayerPed* pPed = pPlayerPool->GetLocalPlayer()->GetPlayerPed();
            if (pPed && !pPed->IsInVehicle() && !pPed->IsAPassenger())
            {
                VEHICLEID sNearestID = pVehiclePool->FindNearestToLocalPlayerPed();
                if (sNearestID < MAX_VEHICLES && pVehiclePool->GetSlotState(sNearestID))
                {
                    CVehicle* pVehicle = pVehiclePool->GetAt(sNearestID);
                    if (pVehicle && pVehicle->m_pVehicle)
                    {
                        if (pVehicle->m_pVehicle->GetDistanceFromLocalPlayerPed() < 5.0f)
                        {
                            ImGui::SameLine();
                            static uint32_t s_lastGTick = 0;
                            if (ImGui::Button("G", vecButSize))
                            {
                                uint32_t now = GetTickCount();
                                if (now - s_lastGTick >= 1000)
                                {
                                    s_lastGTick = now;
                                    pPed->EnterVehicle(pVehicle->m_dwGTAId, true);
                                    pPlayerPool->GetLocalPlayer()->SendEnterVehicleNotification(sNearestID, true);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 4. Situational Ctrl button (L.CTRL motor toggle, debounced 700ms, single key trigger)
    CPlayerPool* pPlayerPool = pNetGame->GetPlayerPool();
    if (pPlayerPool && pPlayerPool->GetLocalPlayer())
    {
        CPlayerPed* pPed = pPlayerPool->GetLocalPlayer()->GetPlayerPed();
        if (pPed && pPed->IsInVehicle() && !pPed->IsAPassenger())
        {
            ImGui::SameLine();
            static uint32_t s_lastCtrlTick = 0;
            if (ImGui::Button("Ctrl", vecButSize))
            {
                uint32_t now = GetTickCount();
                if (now - s_lastCtrlTick >= 700)
                {
                    s_lastCtrlTick = now;
                    LocalPlayerKeys.bKeys[ePadKeys::KEY_ACTION] = true;
                }
            }
        }
    }

    // 5. Expandable row (segunda fileira, sem estourar a largura nem
    // cobrir o centro): F/Y de interacao (o F nao existia em lugar
    // nenhum -- so no painel legado desligado), Tab/N/H e os comandos
    // /inventario e /ajuda, cujos botoes do HUD Java estavam gone.
    if (m_bKeysStatus)
    {
        static uint32_t s_lastTabTick = 0;
        static uint32_t s_lastNTick = 0;
        static uint32_t s_lastHTick = 0;
        static uint32_t s_lastInvTick = 0;
        static uint32_t s_lastAjudaTick = 0;
        uint32_t now = GetTickCount();

        if (ImGui::Button("Tab", vecButSize))
        {
            if (now - s_lastTabTick >= 350)
            {
                s_lastTabTick = now;
                PlayerTabList* tab = playertablist();
                if (tab) {
                    if (tab->visible()) tab->hide();
                    else tab->show();
                }
            }
        }

        ImGui::SameLine();
        if (ImGui::Button("N", vecButSize))
        {
            if (now - s_lastNTick >= 400)
            {
                s_lastNTick = now;
                LocalPlayerKeys.bKeys[ePadKeys::KEY_NO] = true;
            }
        }

        ImGui::SameLine();
        if (ImGui::Button("H", vecButSize))
        {
            if (now - s_lastHTick >= 400)
            {
                s_lastHTick = now;
                LocalPlayerKeys.bKeys[ePadKeys::KEY_CTRL_BACK] = true;
            }
        }

        ImGui::SameLine();
        if (ImGui::Button("INV", ImVec2(nexusLargura("INV", btnW), btnH)))
        {
            if (now - s_lastInvTick >= 700)
            {
                s_lastInvTick = now;
                pNetGame->SendChatCommand("/inventario");
            }
        }

        ImGui::SameLine();
        if (ImGui::Button("AJUDA", ImVec2(nexusLargura("AJUDA", btnW * 1.45f), btnH)))
        {
            if (now - s_lastAjudaTick >= 700)
            {
                s_lastAjudaTick = now;
                pNetGame->SendChatCommand("/ajuda");
            }
        }

        // v1.23 auditoria: CHAT sempre alcancavel. Antes so tocando no
        // chat -- mas chat apagado (fade de 10s) ou ainda sem mensagem
        // nao recebia toque: teclado inalcançavel ate chegar mensagem.
        ImGui::SameLine();
        static uint32_t s_lastChatTick = 0;
        if (ImGui::Button("CHAT", ImVec2(nexusLargura("CHAT", btnW * 1.30f), btnH)))
        {
            if (now - s_lastChatTick >= 500)
            {
                s_lastChatTick = now;
                if (m_chat && m_keyboard) {
                    m_chat->resetFadeTimer();
                    m_keyboard->show(m_chat);
                    m_chat->setKeyboardActive(true);
                }
            }
        }
    }

    // v1.23 auditoria: textdraw selecionavel (SelectTextDraw) sem saida:
    // o jogador ficava preso (sem controle, sem HUD) ate o servidor
    // cancelar. ESC cancela do jeito do SA-MP (clique 0xFFFF).
    if (pNetGame->GetTextDrawPool() && pNetGame->GetTextDrawPool()->GetState())
    {
        ImGui::SameLine();
        static uint32_t s_lastEscTick = 0;
        if (ImGui::Button("ESC", ImVec2(nexusLargura("ESC", btnW), btnH)))
        {
            uint32_t now = GetTickCount();
            if (now - s_lastEscTick >= 500)
            {
                s_lastEscTick = now;
                pNetGame->GetTextDrawPool()->SetSelectState(false, 0);
            }
        }
    }

    ImVec2 winPos = ImGui::GetWindowPos();
    ImVec2 winSize = ImGui::GetWindowSize();
    s_keysWindowRect = ImVec4(winPos.x, winPos.y, winPos.x + winSize.x, winPos.y + winSize.y);

    ImGui::SetWindowFontScale(1.0f);
    ImGui::End();
    ImGui::PopStyleColor(6);
    ImGui::PopStyleVar(4);
}



