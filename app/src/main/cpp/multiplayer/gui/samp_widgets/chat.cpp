#include "chat.h"

#include "../../diag.h"

#include "../gui.h"

#include "../../main.h"

#include "../../game/game.h"

#include "../../net/netgame.h"

#include "../../gui/gui.h"

#include "../settings.h"

#include "java/jniutil.h"

#include "../../playertags.h"



#include <algorithm>

#include <cctype>

#include <cmath>

#include <cstdarg>



extern UI* pUI;

extern CGame* pGame;

extern CNetGame* pNetGame;

extern CSettings* pSettings;

extern CJavaWrapper* pJavaWrapper;



Chat* pChat = nullptr;

std::string Chat::sDevTagNick = "";



static uint64_t GetMonotonicTimeMs()

{

    struct timespec ts;

    clock_gettime(CLOCK_MONOTONIC, &ts);

    return (uint64_t)ts.tv_sec * 1000ULL + (uint64_t)(ts.tv_nsec / 1000000ULL);

}



void Chat::resetFadeTimer()

{

    uint64_t now = GetMonotonicTimeMs();

    m_lastActivityTimeMs = now;

    if (m_fadeState == FadeState::HIDDEN || m_fadeState == FadeState::FADING_OUT) {

        m_fadeState = FadeState::FADING_IN;

        m_fadeTransitionStartTimeMs = now;

    }

}



void Chat::updateFade(uint64_t now)

{

    bool inhibitFade = m_keyboardActive ||

                       (m_scrollPixels > 5.0f) ||

                       m_isInteracting ||

                       m_isDragging ||

                       m_hudEditorOpen;



    if (inhibitFade) {

        m_lastActivityTimeMs = now;

        m_fadeState = FadeState::VISIBLE;

        m_fadeAlpha = 1.0f;

        return;

    }



    if (m_fadeState == FadeState::VISIBLE) {

        if (now - m_lastActivityTimeMs >= CHAT_FADE_DELAY_MS) {

            m_fadeState = FadeState::FADING_OUT;

            m_fadeTransitionStartTimeMs = now;

        }

    }



    if (m_fadeState == FadeState::FADING_OUT) {

        uint64_t elapsed = now - m_fadeTransitionStartTimeMs;

        if (elapsed >= CHAT_FADE_OUT_MS) {

            m_fadeAlpha = 0.0f;

            m_fadeState = FadeState::HIDDEN;

        } else {

            m_fadeAlpha = 1.0f - ((float)elapsed / (float)CHAT_FADE_OUT_MS);

        }

    } else if (m_fadeState == FadeState::FADING_IN) {

        uint64_t elapsed = now - m_fadeTransitionStartTimeMs;

        if (elapsed >= CHAT_FADE_IN_MS) {

            m_fadeAlpha = 1.0f;

            m_fadeState = FadeState::VISIBLE;

            m_lastActivityTimeMs = now;

        } else {

            m_fadeAlpha = (float)elapsed / (float)CHAT_FADE_IN_MS;

        }

    } else if (m_fadeState == FadeState::HIDDEN) {

        m_fadeAlpha = 0.0f;

    }

}



Chat::Chat()

    : ListBox(),

      m_showingChat(true),

      m_keyboardActive(false),

      m_isInteracting(false),

      m_isDragging(false),

      m_touchStartPos(0.0f, 0.0f),

      m_touchLastPos(0.0f, 0.0f),

      m_scrollPixels(0.0f),

      m_pillMin(0.0f, 0.0f),

      m_pillMax(0.0f, 0.0f),

      m_pillVisible(false),

      m_itemSize(0.0f, 0.0f),

      m_fadeState(FadeState::VISIBLE),

      m_lastActivityTimeMs(GetMonotonicTimeMs()),

      m_fadeTransitionStartTimeMs(0),

      m_fadeAlpha(1.0f),

      m_wasFadedOnTouch(false),

      m_hudEditorOpen(false)

{

    pChat = this;

}



void Chat::appendWrappedMessage(const std::string& message, const ImColor& defaultColor)

{

    if (message.empty()) return;



    static bool s_firstChatLogged = false;

    if (!s_firstChatLogged) {

        s_firstChatLogged = true;

        Diag_Breadcrumb("First chat message added (Chat::appendWrappedMessage)");

    }



    std::lock_guard<std::mutex> lock(m_mutex);



    float maxWidth = this->width() - 16.0f;

    if (maxWidth < 120.0f) maxWidth = 400.0f;



    float fontSize = UISettings::chatFontSize();

    if (fontSize < 14.0f) fontSize = 14.0f;



    auto isSpace = [](char c) {

        return c == ' ' || c == '\t' || c == '\r' || c == '\n';

    };



    auto getColorTagAt = [](const std::string& s, size_t i) -> std::string {

        if (i + 7 < s.size() && s[i] == '{' && s[i + 7] == '}') {

            bool validHex = true;

            for (size_t k = 1; k <= 6; ++k) {

                if (!isxdigit((unsigned char)s[i + k])) {

                    validHex = false;

                    break;

                }

            }

            if (validHex) return s.substr(i, 8);

        }

        return "";

    };



    auto measureWidth = [&](const std::string& s) -> float {

        if (s.empty()) return 0.0f;

        if (pUI && pUI->renderer()) {

            return pUI->renderer()->calculateTextSize(s, fontSize).x;

        }

        float visibleChars = 0.0f;

        for (size_t k = 0; k < s.size(); ) {

            std::string tag = getColorTagAt(s, k);

            if (!tag.empty()) {

                k += 8;

            } else {

                if (((unsigned char)s[k] & 0xC0) != 0x80) visibleChars += 1.0f;

                k++;

            }

        }

        return visibleChars * (fontSize * 0.55f);

    };



    std::vector<std::string> wrappedLines;

    std::string currentLine;

    std::string activeColorTag = "";



    size_t i = 0;

    const size_t len = message.size();



    while (i < len)

    {

        char c = message[i];



        if (c == '\r') {

            i++;

            continue;

        }



        if (c == '\n') {

            wrappedLines.push_back(currentLine.empty() ? " " : currentLine);

            currentLine = activeColorTag;

            i++;

            continue;

        }



        std::string tag = getColorTagAt(message, i);

        if (!tag.empty()) {

            activeColorTag = tag;

            currentLine += tag;

            i += 8;

            continue;

        }



        if (c == ' ' || c == '\t') {

            if (!currentLine.empty()) {

                currentLine += c;

            }

            i++;

            continue;

        }



        std::string word;

        std::string wordLastColor = activeColorTag;



        while (i < len && !isSpace(message[i])) {

            std::string innerTag = getColorTagAt(message, i);

            if (!innerTag.empty()) {

                word += innerTag;

                wordLastColor = innerTag;

                i += 8;

            } else {

                word += message[i];

                i++;

            }

        }



        // v1.24: palavra maior que a largura do chat (link, comando
        // longo) era posta inteira e cortada pelo clip: o fim sumia.
        // Quebra a palavra em pedacos que cabem, respeitando tags.
        while (measureWidth(word) > maxWidth && word.size() > 1) {
            size_t corte = word.size() - 1;
            while (corte > 1 && measureWidth(word.substr(0, corte)) > maxWidth) corte--;
            if (corte <= 1) break;
            // nao corta no meio de uma tag {RRGGBB} nem de um UTF-8
            while (corte > 1 && ((unsigned char)word[corte] & 0xC0) == 0x80) corte--;
            std::string pedaco = word.substr(0, corte);
            if (!currentLine.empty() && currentLine != activeColorTag)
                wrappedLines.push_back(currentLine);
            wrappedLines.push_back(activeColorTag + pedaco);
            word = word.substr(corte);
            currentLine = activeColorTag;
        }

        std::string testLine = currentLine + word;

        float testW = measureWidth(testLine);



        if (testW <= maxWidth || currentLine.empty() || currentLine == activeColorTag) {

            currentLine += word;

            activeColorTag = wordLastColor;

        } else {

            wrappedLines.push_back(currentLine);

            currentLine = activeColorTag + word;

            activeColorTag = wordLastColor;

        }

    }



    if (!currentLine.empty() && currentLine != activeColorTag) {

        wrappedLines.push_back(currentLine);

    } else if (wrappedLines.empty() && !currentLine.empty()) {

        wrappedLines.push_back(currentLine);

    }



    float lineHeight = fontSize * 1.35f;

    if (lineHeight < 16.0f) lineHeight = 16.0f;

    int newLinesCount = (int)wrappedLines.size();



    for (const auto& lineText : wrappedLines) {

        m_lines.push_back({lineText, defaultColor});

        if (m_lines.size() > MAX_CHAT_HISTORY) {

            m_lines.pop_front();

        }

    }



    // Auto-follow vs scroll lock

    if (m_scrollPixels > 5.0f) {

        m_scrollPixels += (float)newLinesCount * lineHeight;

    } else {

        m_scrollPixels = 0.0f;

    }

    resetFadeTimer();

}



void Chat::addChatMessage(const std::string& message, const std::string& nick, const ImColor& nick_color)

{

    if (!m_showingChat) return;



    char hexCol[12];

    snprintf(hexCol, sizeof(hexCol), "{%02X%02X%02X}",

        (int)(nick_color.Value.x * 255.0f + 0.5f),

        (int)(nick_color.Value.y * 255.0f + 0.5f),

        (int)(nick_color.Value.z * 255.0f + 0.5f));



    std::string fullMsg = std::string(hexCol) + nick + ": {FFFFFF}" + message;

    appendWrappedMessage(fullMsg, ImColor(1.0f, 1.0f, 1.0f));

}



void Chat::addClientMessage(const std::string& message, const ImColor& color)

{

    if (!m_showingChat) return;

    appendWrappedMessage(message, color);

}



void Chat::addInfoMessage(const std::string& format, ...)

{

    char tmp_buf[512];

    va_list args;

    va_start(args, format);

    vsnprintf(tmp_buf, sizeof(tmp_buf), format.c_str(), args);

    va_end(args);



    if (!m_showingChat) return;

    appendWrappedMessage(std::string(tmp_buf), ImColor(0x00, 0xc8, 0xc8));

}



void Chat::addDebugMessage(const std::string& format, ...)

{

    char tmp_buf[512];

    va_list args;

    va_start(args, format);

    vsnprintf(tmp_buf, sizeof(tmp_buf), format.c_str(), args);

    va_end(args);



    if (!m_showingChat) return;

    appendWrappedMessage(std::string(tmp_buf), ImColor(0xbe, 0xbe, 0xbe));

}



void Chat::touchEvent(const ImVec2& pos, TouchType type) { touchEvent(pos, type, -1); }

void Chat::touchEvent(const ImVec2& pos, TouchType type, int pointerId)

{

    std::lock_guard<std::mutex> lock(m_mutex);

    if (!m_showingChat || !visible()) {

        m_isInteracting = false;

        m_isDragging = false;

        m_wasFadedOnTouch = false;

        m_activePointer = -1;

        return;

    }

    // v1.23 auditoria (multitouch): so o dedo que comecou no chat move/
    // solta o chat. Antes soltar o dedo do joystick/camera com outro
    // dedo no chat abria o teclado do nada e matava a interacao.
    if (m_isInteracting && m_activePointer != -1 && pointerId != -1 &&
        pointerId != m_activePointer) {
        return;
    }



    if (type == TouchType::push)

    {

        bool bInPill = m_pillVisible &&

                       pos.x >= (m_pillMin.x - 20.0f) && pos.x <= (m_pillMax.x + 20.0f) &&

                       pos.y >= (m_pillMin.y - 20.0f) && pos.y <= (m_pillMax.y + 20.0f);



        if (contains(pos) || bInPill) {

            m_isInteracting = true;

            m_activePointer = pointerId;

            m_isDragging = false;

            m_touchStartPos = pos;

            m_touchLastPos = pos;



            resetFadeTimer();

            m_fadeAlpha = 1.0f;

            m_fadeState = FadeState::VISIBLE;

        }

    }

    else if (type == TouchType::move)

    {

        if (m_isInteracting) {

            float moveDistY = std::abs(pos.y - m_touchStartPos.y);

            if (moveDistY > 25.0f) {

                m_isDragging = true;

            }



            if (m_isDragging) {

                float deltaY = pos.y - m_touchLastPos.y;

                m_scrollPixels += deltaY;



                float fontSize = UISettings::chatFontSize();

                float lineHeight = fontSize * 1.35f;

                if (lineHeight < 16.0f) lineHeight = 16.0f;

                int visibleCount = (int)(height() / lineHeight);

                float maxScroll = std::max(0.0f, (float)((int)m_lines.size() - visibleCount) * lineHeight);



                if (m_scrollPixels > maxScroll) m_scrollPixels = maxScroll;

                if (m_scrollPixels < 0.0f) m_scrollPixels = 0.0f;

            }

            m_touchLastPos = pos;

        }

    }

    else if (type == TouchType::pop)

    {

        if (m_isInteracting) {

            if (!m_isDragging) {

                // v1.23 auditoria: tocar na pilula so volta p/ as
                // mensagens novas; antes tambem abria o teclado.
                bool bPillTap = m_pillVisible &&

                    pos.x >= (m_pillMin.x - 20.0f) && pos.x <= (m_pillMax.x + 20.0f) &&

                    pos.y >= (m_pillMin.y - 20.0f) && pos.y <= (m_pillMax.y + 20.0f);

                if (bPillTap)
                {

                    m_scrollPixels = 0.0f;

                }



                else if (pUI && (!pUI->playertablist() || !pUI->playertablist()->visible())) {

                    if (pUI->keyboard()) {

                        pUI->keyboard()->show(this);

                        m_keyboardActive = true;

                    }

                }

            }

            m_isInteracting = false;

            m_isDragging = false;

            m_wasFadedOnTouch = false;

            m_activePointer = -1;

        }

    }

}



bool Chat::isKeyboardActive()
{
    // v1.23 CAUSA RAIZ (video 0-19s: sem joystick/botoes/fileira, so
    // camera): m_keyboardActive ficava true com o teclado ja fechado
    // (envio vazio retornava sem limpar; hide() nao limpava). Com a
    // flag presa, esconderBotoes estacionava todos os widgets e a
    // fileira sumia -- "botao de andar/atirar/mirar/correr nao
    // funciona". Auto-cura: teclado nativo fechado = flag falsa.
    // (Teclado Android/Java nao usa visible(); la quem limpa e o
    // Keyboard::hide(), chamado no envio/fechamento.)
    if (m_keyboardActive && pSettings && !pSettings->Get().iAndroidKeyboard &&
        pUI && pUI->keyboard() && !pUI->keyboard()->visible())
    {
        m_keyboardActive = false;
    }
    return m_keyboardActive;
}

void Chat::keyboardEvent(const std::string& input)

{

    // v1.23: envio vazio/fechar sem texto tambem encerra o estado de
    // digitacao (antes retornava com a flag presa em true).
    if (input.empty())
    {
        m_keyboardActive = false;
        if (pUI && pUI->keyboard()) pUI->keyboard()->hide();
        return;
    }
    if (!pNetGame) { m_keyboardActive = false; return; }



    if (input[0] == '/')

    {

        if (!commandClient(input))

            pNetGame->SendChatCommand(input.c_str());

    }

    else

        pNetGame->SendChatMessage(input.c_str());



    if (pUI && pUI->keyboard())

        pUI->keyboard()->hide();



    m_keyboardActive = false;

}



bool Chat::commandClient(const std::string& command)

{

    if (command == "/tab")

    {

        PlayerTabList* tab = pUI ? pUI->playertablist() : nullptr;

        if (pNetGame && tab) {

            pNetGame->UpdatePlayerScoresAndPings();

            tab->show();

        }

        return true;

    }



    if (command == "/hidechat")

    {

        if (pChat) pChat->toggleVisibility();

        return true;

    }



    if (command == "/fpsinfo")

    {

        if (pUI) {

            pUI->ToggleFPSInfo();

        }

        return true;

    }



    if (command == "/hudeditor")

    {

        if (pJavaWrapper) {

            pJavaWrapper->ShowHudEditor();

        }

        return true;

    }



    return false;

}



void Chat::draw(ImGuiRenderer* renderer)

{

    if (Diag_IsNoChat()) return;

    if (!renderer) return;



    std::lock_guard<std::mutex> lock(m_mutex);

    if (!m_showingChat || !visible()) return;

    if (m_lines.empty()) return;



    uint64_t now = GetMonotonicTimeMs();

    updateFade(now);



    if (m_fadeAlpha <= 0.005f) {

        return; // Fully hidden

    }



    float oldAlpha = ImGui::GetStyle().Alpha;

    ImGui::GetStyle().Alpha = oldAlpha * m_fadeAlpha;



    ImVec2 pos = absolutePosition();

    ImVec2 sz = size();
    // v1.19: fundo so atras das linhas que existem (antes a caixa
    // inteira de 7 linhas virava um retangulo cinza mesmo com 3
    // mensagens, como no login do video). Acompanha o fade.
    float fontSizeBg = UISettings::chatFontSize();
    float lineHeightBg = fontSizeBg * 1.35f;
    if (lineHeightBg < 16.0f) lineHeightBg = 16.0f;
    int linhasVisiveis = (int)m_lines.size();
    int maxLinhas = (int)(sz.y / lineHeightBg);
    if (maxLinhas < 1) maxLinhas = 1;
    if (linhasVisiveis > maxLinhas) linhasVisiveis = maxLinhas;
    float bgH = (float)linhasVisiveis * lineHeightBg;
    {
        // v1.23: sem caixa gigante -- fundo so atras das linhas que
        // existem, na largura do texto medido (tags {RRGGBB} fora da
        // conta), alfa baixo. Texto continua legivel pelo contorno
        // do drawText; o fundo nao cobre a tela nem o centro.
        int bgAlpha = (int)(38.0f * m_fadeAlpha);
        float bgW = 0.0f;
        int primeira = (int)m_lines.size() - linhasVisiveis;
        if (primeira < 0) primeira = 0;
        for (int i = primeira; i < (int)m_lines.size(); ++i) {
            std::string limpa;
            const std::string& t = m_lines[i].text;
            for (size_t k = 0; k < t.size(); ) {
                if (t[k] == '{' && k + 7 < t.size() && t[k + 7] == '}') { k += 8; continue; }
                limpa += t[k++];
            }
            float w = renderer->calculateTextSize(limpa, fontSizeBg).x;
            if (w > bgW) bgW = w;
        }
        bgW += 16.0f;
        if (bgW > sz.x + 8.0f) bgW = sz.x + 8.0f;
        if (bgAlpha > 0 && bgH > 0.0f && bgW > 0.0f) {
            renderer->drawRoundedRect(ImVec2(pos.x - 4.0f, pos.y + sz.y - bgH - 4.0f),
                                      ImVec2(pos.x - 4.0f + bgW, pos.y + sz.y + 4.0f),
                                      ImColor(10, 8, 18, bgAlpha), 10.0f, true);
        }
    }

    float fontSize = UISettings::chatFontSize();

    float lineHeight = fontSize * 1.35f;

    if (lineHeight < 16.0f) lineHeight = 16.0f;



    int totalLines = (int)m_lines.size();

    int visibleCount = (int)(sz.y / lineHeight);

    if (visibleCount < 1) visibleCount = 1;



    float maxScroll = std::max(0.0f, (float)(totalLines - visibleCount) * lineHeight);

    if (m_scrollPixels > maxScroll) m_scrollPixels = maxScroll;

    if (m_scrollPixels < 0.0f) m_scrollPixels = 0.0f;



    // Viewport scissor clipping

    renderer->pushClipRect(pos, ImVec2(pos.x + sz.x, pos.y + sz.y), true);



    float yBottom = pos.y + sz.y;

    for (int i = 0; i < totalLines; ++i) {

        float lineY = yBottom - (float)(totalLines - i) * lineHeight + m_scrollPixels;

        if (lineY + lineHeight < pos.y || lineY > pos.y + sz.y) {

            continue;

        }

        ImVec2 linePos(pos.x + 4.0f, lineY);

        renderer->drawText(linePos, m_lines[i].baseColor, m_lines[i].text, true, fontSize);

    }



    renderer->popClipRect();



    // Show jump-to-bottom indicator if scrolled up

    if (m_scrollPixels > 10.0f) {

        m_pillVisible = true;

        float pillW = 150.0f;

        float pillH = 28.0f;

        m_pillMin = ImVec2(pos.x + sz.x - pillW - 8.0f, pos.y + sz.y - pillH - 4.0f);

        m_pillMax = ImVec2(m_pillMin.x + pillW, m_pillMin.y + pillH);



        // Dark pill with gold border

        renderer->drawRoundedRect(m_pillMin, m_pillMax, ImColor(18, 16, 26, 220), pillH * 0.5f, true);

        renderer->drawRoundedRect(m_pillMin, m_pillMax, ImColor(218, 165, 32, 230), pillH * 0.5f, false, 1.5f);



        const char* pillText = "mensagens novas";

        float pillFontSize = 13.0f;

        ImVec2 textSz = renderer->calculateTextSize(pillText, pillFontSize);

        ImVec2 textPos(m_pillMin.x + (pillW - textSz.x) * 0.5f, m_pillMin.y + (pillH - textSz.y) * 0.5f);

        renderer->drawText(textPos, ImColor(255, 255, 255, 240), pillText, true, pillFontSize);

    } else {

        m_pillVisible = false;

    }



    ImGui::GetStyle().Alpha = oldAlpha;

}



extern "C"

JNIEXPORT void JNICALL

Java_com_glory_game_ui_HudEditorDialog_setChatEditorOpen(JNIEnv* env, jclass clazz, jboolean open)

{

    if (pChat) {

        pChat->setHudEditorOpen(open);

    }

}

