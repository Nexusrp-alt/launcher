#pragma once

#define MAX_SETTINGS_STRING	0x7F

struct stSettings
{
    // client
    char szNickName[24+1];
    char szHost[MAX_SETTINGS_STRING+1];
    int iPort;
    char szPassword[MAX_SETTINGS_STRING+1];
    char szVersion[MAX_SETTINGS_STRING+1];

    // debug
    bool bDebug;
    bool bOnline;
    bool bAutoAim;

    // gui
    char szFont[40];
    float fFontSize;
    int iFontOutline;
    float fChatPosX;
    float fChatPosY;
    float fChatSizeX;
    float fChatSizeY;
    int iChatMaxMessages;
    int iChatLines; // B2: linhas visiveis do chat (chatlines= do ini)
    float fButtonScale;   // v1.21: tamanho dos botoes (buttonscale=, 0.70-1.30, padrao 1)
    float fButtonOpacity; // v1.21: transparencia/opacidade (buttonopacity=, 0.30-1, padrao 1)
    float fSpawnScreenPosX;
    float fSpawnScreenPosY;
    float fSpawnScreenSizeX;
    float fSpawnScreenSizeY;
    float fHealthBarWidth;
    float fHealthBarHeight;
    float fScoreBoardSizeX;
    float fScoreBoardSizeY;
    bool bPassengerUseTexture;
    float fPassengerTextureSize;
    float fPassengerTextureX;
    float fPassengerTextureY;
    bool bVoiceChatEnable;
    int iVoiceChatKey;
    float fVoiceChatSize;
    float fVoiceChatPosX;
    float fVoiceChatPosY;

    bool iAndroidKeyboard;
    bool iCutout;
    bool iFPSCounter;
    bool iHPArmourText;
    bool iOutfitGuns;
    bool iPCMoney;
    bool iRadarRect;
    bool iFirstPerson;

    int iFPSCount;

    bool iDialog;

    // FPS info setting (добавляем)
    bool bFPSInfo;

    // hud radar (converted from old launcher [hud] keys)
    float fHudRadarX;
    float fHudRadarY;
    float fHudRadarScale;
    float fHudRadarScaleY;

    // shoot / attack button
    float fButtonAttackX;
    float fButtonAttackY;
    float fButtonAttackSize;
    float fButtonAttackSensitivity;
    int iButtonAttackNew;
};

class CSettings
{
public:
    CSettings();
    ~CSettings();

    stSettings& Get() { return m_Settings; }

    void SetFPSInfo(bool enabled);
    bool GetFPSInfo() const;

private:
    void SaveSettings();
    struct stSettings m_Settings;
};