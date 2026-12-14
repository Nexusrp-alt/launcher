#pragma once

class Spawn : public Layout
{
public:
    Spawn();
    virtual void draw(ImGuiRenderer* renderer) override;

private:
    Button* m_buttonPrev;
    Button* m_buttonSpawn;
    Button* m_buttonNext;
};