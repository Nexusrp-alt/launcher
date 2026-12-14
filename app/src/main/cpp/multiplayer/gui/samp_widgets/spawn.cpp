#include "../gui.h"
#include "../../game/game.h"
#include "../../net/netgame.h"

extern CNetGame* pNetGame;
extern UI* pUI;

Spawn::Spawn()
        : Layout(Orientation::HORIZONTAL)
{
    m_buttonPrev = new Button(std::string((const char*)u8"<<"), UISettings::fontSize());
    m_buttonSpawn = new Button(std::string((const char*)u8"Spawn"), UISettings::fontSize());
    m_buttonNext = new Button(std::string((const char*)u8">>"), UISettings::fontSize());

    m_buttonPrev->setCallback([]() { if (pNetGame) pNetGame->SendPrevClass(); });
    m_buttonSpawn->setCallback([]() { if (pNetGame) pNetGame->SendSpawn(); });
    m_buttonNext->setCallback([]() { if (pNetGame) pNetGame->SendNextClass(); });

    // v1.23 auditoria: os 3 botoes nasciam invisiveis e ninguem ligava:
    // na selecao de classe nao havia como apertar Spawn. O draw abaixo
    // esconde o conjunto atras de dialogo/teclado (login), entao o
    // fluxo normal nao muda.
    m_buttonPrev->setVisible(true);
    m_buttonSpawn->setVisible(true);
    m_buttonNext->setVisible(true);

    this->addChild(m_buttonPrev);
    this->addChild(m_buttonSpawn);
    this->addChild(m_buttonNext);
}
extern bool g_bNexusJavaDialogVisible;
void Spawn::draw(ImGuiRenderer* renderer)
{
    if (g_bNexusJavaDialogVisible) return;
    if (pUI && ((pUI->dialog() && pUI->dialog()->visible()) ||
                (pUI->keyboard() && pUI->keyboard()->visible()) ||
                (pUI->chat() && pUI->chat()->isKeyboardActive()))) return;
    Layout::draw(renderer);
}
