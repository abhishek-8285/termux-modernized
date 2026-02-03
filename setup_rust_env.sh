#!/data/data/com.termux/files/usr/bin/bash

echo "🚀 Installing Rust-Powered Toolchain..."
echo "-------------------------------------"

# 1. Update Packages
echo "[1/4] Updating Repositories..."
pkg update -y

# 2. Install Tools
echo "[2/4] Installing: zellij starship eza bat lazygit helix git..."
pkg install -y zellij starship eza bat lazygit helix git

# 3. Configure Bash
echo "[3/4] Configuring .bashrc..."
BASHRC="$HOME/.bashrc"
touch "$BASHRC"

# Add Starship only if not present
if ! grep -q "starship init bash" "$BASHRC"; then
    echo 'eval "$(starship init bash)"' >> "$BASHRC"
    echo " -> Added Starship prompt"
fi

# Add Eza alias only if not present
if ! grep -q "alias ls='eza" "$BASHRC"; then
    echo "alias ls='eza --icons'" >> "$BASHRC"
    echo " -> Added 'ls' -> 'eza' alias"
fi

# 4. Configure Helix (Minimal default)
echo "[4/4] Setting up Helix defaults..."
mkdir -p ~/.config/helix
echo 'theme = "dracula"' > ~/.config/helix/config.toml

echo ""
echo "✅ Installation Complete!"
echo "Please restart Termux or type 'source ~/.bashrc' to see the magic."
