#pragma once

#include <string>

struct Glory
{
    std::string szHost = "179.198.105.167";
    int iPort = 7711;
};

inline Glory GetGlory()
{
    Glory config;
    return config;
}
