#!/data/data/com.termux/files/usr/bin/bash
mkdir -p $HOME/.ssh
if [ -f /sdcard/id_rsa.pub ]; then
    cat /sdcard/id_rsa.pub >> $HOME/.ssh/authorized_keys
    chmod 600 $HOME/.ssh/authorized_keys
    chmod 700 $HOME/.ssh
    echo "SSH Key Added Successfully"
else
    echo "Error: /sdcard/id_rsa.pub not found"
fi
