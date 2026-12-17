// Copyright (c) 2023-2026 Orange. All rights reserved.
// This software is distributed under the BSD 3-Clause-clear License, the text of which is available
// at https://spdx.org/licenses/BSD-3-Clause-Clear.html or see the "LICENSE" file for more details.
package org.khiops.e2e;

import java.awt.Rectangle;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

final class SwingScenarioConnection implements AutoCloseable
{
        private final Path agentJar;
        private final ServerSocket server;
        private final String token = UUID.randomUUID().toString();
        private Socket socket;
        private DataInputStream input;
        private DataOutputStream output;

        SwingScenarioConnection() throws IOException
        {
                agentJar = Files.createTempFile("khiops-scenario-agent-", ".jar");
                Manifest manifest = new Manifest();
                manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
                manifest.getMainAttributes().putValue("Premain-Class", SwingScenarioAgent.class.getName());
                String classPath = SwingScenarioAgent.class.getName().replace('.', '/') + ".class";
                try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(agentJar), manifest);
                     InputStream classFile = SwingScenarioAgent.class.getClassLoader().getResourceAsStream(classPath)) {
                        if (classFile == null)
                                throw new IOException("Cannot locate " + classPath);
                        jar.putNextEntry(new JarEntry(classPath));
                        classFile.transferTo(jar);
                        jar.closeEntry();
                }
                server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
                server.setSoTimeout(Integer.getInteger("khiops.startup.wait.millis", 30000));
        }

        void configure(Map<String, String> environment)
        {
                String option = "\"-javaagent:" + agentJar + "=" + server.getLocalPort() + ":" + token + "\"";
                String existing = environment.get("JAVA_TOOL_OPTIONS");
                environment.put("JAVA_TOOL_OPTIONS", existing == null ? option : existing + " " + option);
        }

        void connect() throws IOException
        {
                socket = server.accept();
                socket.setSoTimeout(Integer.getInteger("khiops.dialog.wait.millis", 10000));
                input = new DataInputStream(socket.getInputStream());
                output = new DataOutputStream(socket.getOutputStream());
                if (!token.equals(input.readUTF()))
                        throw new IOException("Invalid scenario agent token");
        }

        String request(String command, String title, String label) throws IOException
        {
                output.writeUTF(command);
                output.writeUTF(title);
                output.writeUTF(label);
                output.flush();
                String response = input.readUTF();
                if (response.startsWith("ERROR:"))
                        throw new IOException(response);
                return response;
        }

        Rectangle bounds(String command, String title, String label) throws IOException
        {
                return parseBounds(request(command, title, label));
        }

        static Rectangle parseBounds(String response) throws IOException
        {
                String[] parts = response.split(",");
                if (parts.length != 4)
                        throw new IOException("Invalid scenario agent bounds: " + response);
                try {
                        return new Rectangle(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                                             Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
                } catch (NumberFormatException e) {
                        throw new IOException("Invalid scenario agent bounds: " + response, e);
                }
        }

        @Override public void close() throws IOException
        {
                try {
                        if (socket != null)
                                socket.close();
                } finally {
                        try {
                                server.close();
                        } finally {
                                Files.deleteIfExists(agentJar);
                        }
                }
        }
}
